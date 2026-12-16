use std::{f64::consts::TAU, ptr, slice, sync::OnceLock};

const RATE: f32 = 22_050.0;
const FRAME: usize = 1024;
const HOP: usize = 256;
const BINS: usize = FRAME / 2 + 1;
const CHROMA: usize = 12;
const FEATURES: usize = 9 + CHROMA;

struct Tables {
    window: [f32; FRAME],
    permutation: [usize; FRAME],
    twiddle: [[f32; 2]; FRAME / 2],
    band: [usize; BINS],
    band_count: [f32; 4],
    pitch: [i8; BINS],
}

impl Tables {
    fn shared() -> &'static Self {
        static TABLES: OnceLock<Tables> = OnceLock::new();
        TABLES.get_or_init(|| {
            let band: [usize; BINS] = std::array::from_fn(|i| {
                let hz = i as f32 * RATE / FRAME as f32;
                [160.0, 600.0, 3_000.0].iter().take_while(|&&edge| hz >= edge).count()
            });
            Self {
                window: std::array::from_fn(|i| (0.5 - 0.5 * (TAU * i as f64 / (FRAME - 1) as f64).cos()) as f32),
                permutation: std::array::from_fn(|i: usize| i.reverse_bits() >> (usize::BITS - FRAME.ilog2())),
                twiddle: std::array::from_fn(|i| {
                    let (sin, cos) = (TAU * i as f64 / FRAME as f64).sin_cos();
                    [cos as f32, -sin as f32]
                }),
                band,
                band_count: std::array::from_fn(|group| band[1..].iter().filter(|&&b| b == group).count() as f32),
                pitch: std::array::from_fn(|i| {
                    let hz = i as f32 * RATE / FRAME as f32;
                    if !(110.0..=4_200.0).contains(&hz) {
                        -1
                    } else {
                        (69.0 + 12.0 * ((hz / 440.0).ln() / 2.0_f32.ln())).round() as i8 % 12
                    }
                }),
            }
        })
    }
}

pub struct Analyzer {
    tables: &'static Tables,
    ring: [f32; FRAME],
    real: [f32; FRAME],
    imaginary: [f32; FRAME],
    previous_log: [f32; BINS],
    write_index: usize,
    total_samples: usize,
    since_hop: usize,
    resample_position: f64,
    previous_sample: f32,
    resampled: Vec<f32>,
    // Accumulated chroma, followed by fixed-width rows of per-frame features.
    results: Vec<f32>,
}

impl Analyzer {
    fn new() -> Self {
        let mut results = Vec::with_capacity(CHROMA + FEATURES * 4096);
        results.resize(CHROMA, 0.0);
        Self {
            tables: Tables::shared(),
            ring: [0.0; FRAME],
            real: [0.0; FRAME],
            imaginary: [0.0; FRAME],
            previous_log: [0.0; BINS],
            write_index: 0,
            total_samples: 0,
            since_hop: 0,
            resample_position: 0.0,
            previous_sample: 0.0,
            resampled: Vec::new(),
            results,
        }
    }

    fn feed(&mut self, pcm: &[u8], channels: usize, input_rate: u32, capture: bool) {
        self.resampled.clear();
        let step = input_rate as f64 / RATE as f64;
        for frame in pcm.chunks_exact(channels * 2) {
            let sum: i32 = frame.chunks_exact(2).map(|bytes| i16::from_le_bytes([bytes[0], bytes[1]]) as i32).sum();
            let current = (sum as f32 / 32_768.0) / channels as f32;
            while self.resample_position <= 1.0 {
                let sample = self.previous_sample + (current - self.previous_sample) * self.resample_position as f32;
                if capture {
                    self.resampled.push(sample);
                }
                self.push(sample);
                self.resample_position += step;
            }
            self.resample_position -= 1.0;
            self.previous_sample = current;
        }
    }

    fn push(&mut self, sample: f32) {
        self.ring[self.write_index] = sample;
        self.write_index = (self.write_index + 1) & (FRAME - 1);
        self.total_samples += 1;
        if self.total_samples >= FRAME {
            self.since_hop += 1;
            if self.since_hop == HOP {
                self.since_hop = 0;
                self.analyze_frame();
            }
        }
    }

    fn analyze_frame(&mut self) {
        let mut energy = 0.0_f64;
        for i in 0..FRAME {
            let sample = self.ring[(self.write_index + i) & (FRAME - 1)];
            energy += (sample * sample) as f64;
            self.real[self.tables.permutation[i]] = sample * self.tables.window[i];
        }
        self.imaginary.fill(0.0);
        self.fft();

        let mut band_rise = [0.0_f32; 4];
        let mut frame_chroma = [0.0_f32; CHROMA];
        let mut low = 0.0;
        let mut total = 0.0;
        let mut weighted = 0.0;
        let mut voice = 0.0;
        let mut voice_log = 0.0;
        // Cutoffs in FFT bins at 22,050 Hz. The endpoints are inclusive.
        const LOW_END: usize = 7;
        const VOICE_START: usize = 46;
        const VOICE_END: usize = 186;
        const HARMONY_START: usize = 14;
        for i in 1..BINS {
            let power = self.real[i] * self.real[i] + self.imaginary[i] * self.imaginary[i];
            let magnitude = power.sqrt();
            let compressed = (1.0 + 1_000.0 * magnitude).ln();
            band_rise[self.tables.band[i]] += (compressed - self.previous_log[i]).max(0.0);
            self.previous_log[i] = compressed;
            let power = magnitude * magnitude;
            total += power;
            weighted += power * i as f32;
            if i <= LOW_END {
                low += power;
            }
            if (VOICE_START..=VOICE_END).contains(&i) {
                voice += power;
                voice_log += (power + 1e-10).ln();
            }
            let pitch = self.tables.pitch[i];
            if pitch >= 0 {
                self.results[pitch as usize] += magnitude;
                if i >= HARMONY_START {
                    frame_chroma[pitch as usize] += magnitude;
                }
            }
        }

        let weights = [1.0, 0.8, 0.55, 0.2];
        let mut onset = 0.0;
        for i in 0..4 {
            onset += weights[i] * band_rise[i] / self.tables.band_count[i];
        }
        let ratio = |value| if total > 0.0 { value / total } else { 0.0 };
        let voice_bins = (VOICE_END - VOICE_START + 1) as f32;
        let flatness = if voice > 0.0 {
            ((voice_log / voice_bins).exp() / (voice / voice_bins)).clamp(0.0, 1.0)
        } else {
            1.0
        };
        self.results.extend_from_slice(&[
            onset,
            (energy / FRAME as f64).sqrt() as f32,
            ratio(low),
            ratio(weighted) * RATE / FRAME as f32,
            voice,
            ratio(voice),
            1.0 - flatness,
            band_rise[0] / self.tables.band_count[0],
            0.5 * (band_rise[2] / self.tables.band_count[2] + band_rise[3] / self.tables.band_count[3]),
        ]);
        self.results.extend_from_slice(&frame_chroma);
    }

    fn fft(&mut self) {
        let mut len = 2;
        while len <= FRAME {
            let half = len / 2;
            let stride = FRAME / len;
            let real = self.real.chunks_exact_mut(len);
            let imaginary = self.imaginary.chunks_exact_mut(len);
            for (r, i) in real.zip(imaginary) {
                let (even_r, odd_r) = r.split_at_mut(half);
                let (even_i, odd_i) = i.split_at_mut(half);
                for k in 0..half {
                    let [wr, wi] = self.tables.twiddle[k * stride];
                    let odd_real = odd_r[k] * wr - odd_i[k] * wi;
                    let odd_imag = odd_r[k] * wi + odd_i[k] * wr;
                    odd_r[k] = even_r[k] - odd_real;
                    odd_i[k] = even_i[k] - odd_imag;
                    even_r[k] += odd_real;
                    even_i[k] += odd_imag;
                }
            }
            len *= 2;
        }
    }
}

#[no_mangle]
pub extern "C" fn crossmix_analysis_create() -> *mut Analyzer {
    Box::into_raw(Box::new(Analyzer::new()))
}

#[no_mangle]
pub unsafe extern "C" fn crossmix_analysis_destroy(analyzer: *mut Analyzer) {
    if !analyzer.is_null() {
        drop(unsafe { Box::from_raw(analyzer) });
    }
}

#[no_mangle]
pub unsafe extern "C" fn crossmix_analysis_feed(
    analyzer: *mut Analyzer, pcm: *const u8, bytes: usize, channels: u32, rate: u32, capture: bool,
) -> i32 {
    let Some(analyzer) = (unsafe { analyzer.as_mut() }) else {
        return -1;
    };
    if pcm.is_null()
        || !(1..=32).contains(&channels) || !(1_000..=768_000).contains(&rate)
    {
        return -1;
    }
    analyzer.feed(unsafe { slice::from_raw_parts(pcm, bytes) }, channels as usize, rate, capture);
    analyzer.resampled.len() as i32
}

#[no_mangle]
pub unsafe extern "C" fn crossmix_analysis_read(
    analyzer: *const Analyzer, pcm: bool, len: *mut usize,
) -> *const f32 {
    if len.is_null() {
        return ptr::null();
    }
    let Some(analyzer) = (unsafe { analyzer.as_ref() }) else {
        unsafe { *len = 0 };
        return ptr::null();
    };
    let values = if pcm { &analyzer.resampled } else { &analyzer.results };
    unsafe { *len = values.len() };
    values.as_ptr()
}

#[no_mangle]
pub unsafe extern "C" fn crossmix_analysis_duration(analyzer: *const Analyzer) -> i64 {
    unsafe { analyzer.as_ref() }.map_or(0, |value| value.total_samples as i64 * 1000 / RATE as i64)
}

