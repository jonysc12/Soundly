use std::{f32::consts::PI, ptr, slice};

const SLOTS: usize = 14;
const BLOCK_FRAMES: usize = 64;
const GAIN_FLOOR_DB: f32 = 0.01;
const STATE_FLOOR: f32 = 1e-12;
const WIDTH_TOLERANCE: f32 = 0.003;
const BALANCE_TOLERANCE: f32 = 0.0005;
const CEILING: f32 = 0.96;

#[derive(Clone, Copy, Default)]
struct Coefficients {
    a1: f32,
    a2: f32,
    a3: f32,
}

impl Coefficients {
    fn new(g: f32, k: f32) -> Self {
        let a1 = 1.0 / (1.0 + g * (g + k));
        let a2 = g * a1;
        Self { a1, a2, a3: g * a2 }
    }
}

#[derive(Clone, Copy, Default)]
struct FilterState {
    ic1: f32,
    ic2: f32,
}

impl FilterState {
    #[inline]
    fn tick(&mut self, coeff: Coefficients, input: f32) -> (f32, f32) {
        let v3 = input - self.ic2;
        let v1 = coeff.a1 * self.ic1 + coeff.a2 * v3;
        let v2 = self.ic2 + coeff.a2 * self.ic1 + coeff.a3 * v3;
        self.ic1 = 2.0 * v1 - self.ic1;
        self.ic2 = 2.0 * v2 - self.ic2;
        (v1, v2)
    }

    fn clear_denormals(&mut self) {
        if self.ic1.abs() < STATE_FLOOR { self.ic1 = 0.0; }
        if self.ic2.abs() < STATE_FLOOR { self.ic2 = 0.0; }
    }
}

#[derive(Clone, Copy)]
enum FilterKind {
    Bell,
    LowShelf,
    HighShelf,
}

#[derive(Clone, Copy)]
struct FilterSpec {
    base: f32,
    kind: FilterKind,
}

#[derive(Clone, Copy, Default)]
struct Filter {
    coeff: Coefficients,
    input: f32,
    band: f32,
    low: f32,
}

impl Filter {
    fn new(spec: FilterSpec, gain: f32, log_q: f32) -> Self {
        let a = 10.0_f64.powf((gain / 40.0) as f64) as f32;
        let q = log_q.exp();
        let (g, k, input, band, low) = match spec.kind {
            FilterKind::Bell => {
                let k = 1.0 / (q * a);
                (spec.base, k, 1.0, k * (a * a - 1.0), 0.0)
            }
            FilterKind::LowShelf => {
                let k = 1.0 / q;
                (spec.base / a.sqrt(), k, 1.0, k * (a - 1.0), a * a - 1.0)
            }
            FilterKind::HighShelf => {
                let k = 1.0 / q;
                (spec.base * a.sqrt(), k, a * a, k * (1.0 - a) * a, 1.0 - a * a)
            }
        };
        Self { coeff: Coefficients::new(g, k), input, band, low }
    }

    #[inline]
    fn tick(self, state: &mut FilterState, sample: f32) -> f32 {
        let (band, low) = state.tick(self.coeff, sample);
        self.input * sample + self.band * band + self.low * low
    }

    fn process(self, samples: &mut [f32], states: &mut [FilterState]) {
        match states {
            [mono] => {
                let mut state = *mono;
                for sample in samples { *sample = self.tick(&mut state, *sample); }
                *mono = state;
            }
            [left, right] => {
                let mut l = *left;
                let mut r = *right;
                for frame in samples.chunks_exact_mut(2) {
                    frame[0] = self.tick(&mut l, frame[0]);
                    frame[1] = self.tick(&mut r, frame[1]);
                }
                *left = l;
                *right = r;
            }
            channels => {
                for frame in samples.chunks_exact_mut(channels.len()) {
                    for (sample, state) in frame.iter_mut().zip(channels.iter_mut()) {
                        *sample = self.tick(state, *sample);
                    }
                }
            }
        }
    }
}

#[derive(Clone, Copy, PartialEq)]
struct Tuning {
    gains: [f32; SLOTS],
    log_q: [f32; SLOTS],
    preamp: f32,
    width: f32,
    balance: f32,
}

impl Default for Tuning {
    fn default() -> Self {
        Self { gains: [0.0; SLOTS], log_q: [0.707_f32.ln(); SLOTS], preamp: 0.0, width: 1.0, balance: 0.0 }
    }
}

impl Tuning {
    fn flat(self) -> bool {
        self.balance.abs() < BALANCE_TOLERANCE && self.preamp.abs() < GAIN_FLOOR_DB
            && (self.width - 1.0).abs() < WIDTH_TOLERANCE
            && self.gains.iter().all(|gain| gain.abs() < GAIN_FLOOR_DB)
    }

    fn near(self, other: Self) -> bool {
        (self.balance - other.balance).abs() < BALANCE_TOLERANCE
            && (self.preamp - other.preamp).abs() < GAIN_FLOOR_DB
            && (self.width - other.width).abs() < WIDTH_TOLERANCE
            && self.gains.iter().zip(other.gains).all(|(now, target)| (now - target).abs() < GAIN_FLOOR_DB)
    }

    fn glide(&mut self, target: Self, rate: f32) {
        let step = |value: &mut f32, to: f32| {
            let diff = to - *value;
            let next = *value + diff * rate;
            *value = if diff.abs() <= 1e-5 || next == *value { to } else { next };
        };
        for i in 0..SLOTS {
            step(&mut self.gains[i], target.gains[i]);
            step(&mut self.log_q[i], target.log_q[i]);
        }
        step(&mut self.preamp, target.preamp);
        step(&mut self.width, target.width);
        step(&mut self.balance, target.balance);
    }
}

struct StereoWidth {
    coeff: Coefficients,
    state: FilterState,
    scale: f32,
}

impl StereoWidth {
    #[inline]
    fn apply(&mut self, frame: &mut [f32], width: f32) {
        let mid = (frame[0] + frame[1]) * 0.5;
        let side = (frame[0] - frame[1]) * 0.5;
        let (_, low) = self.state.tick(self.coeff, side);
        let widened = low + (side - low) * width;
        frame[0] = (mid + widened) * self.scale;
        frame[1] = (mid - widened) * self.scale;
    }
}

struct Limiter {
    enabled: bool,
    envelope: f32,
    release: f32,
}

impl Limiter {
    #[inline]
    fn gain(&mut self, peak: f32) -> f32 {
        if !self.enabled { return 1.0; }
        let release = self.envelope + (1.0 - self.envelope) * self.release;
        let allowed = if peak > CEILING { CEILING / peak } else { 1.0 };
        // One gain for the entire frame preserves the stereo image. The immediate
        // peak bound works without delaying the audio for lookahead.
        self.envelope = release.min(allowed);
        self.envelope
    }
}

pub struct Equalizer {
    channels: usize,
    layout: [FilterSpec; SLOTS],
    filters: [Filter; SLOTS],
    active_slots: [usize; SLOTS],
    active_count: usize,
    active: [bool; SLOTS],
    states: Vec<FilterState>,
    scratch: Vec<f32>,
    width: StereoWidth,
    limiter: Limiter,
    target: Tuning,
    current: Tuning,
    channel_gain: [f32; 2],
    glide_rate: f32,
    until_update: usize,
}

impl Equalizer {
    fn new(rate: u32, channels: usize, layout: [FilterSpec; SLOTS]) -> Self {
        let cutoff = 140.0_f32.clamp(20.0, rate as f32 * 0.45);
        let anchor = ((PI * cutoff / rate as f32) as f64).tan() as f32;
        Self {
            channels, layout,
            filters: [Filter::default(); SLOTS],
            active_slots: [0; SLOTS],
            active_count: 0,
            active: [false; SLOTS],
            states: vec![FilterState::default(); channels * SLOTS],
            scratch: vec![0.0; BLOCK_FRAMES * channels],
            width: StereoWidth {
                coeff: Coefficients::new(anchor, std::f32::consts::SQRT_2),
                state: FilterState::default(),
                scale: 1.0,
            },
            limiter: Limiter {
                enabled: true,
                envelope: 1.0,
                release: (1.0 - (-1.0 / (0.085 * rate as f64)).exp()) as f32,
            },
            target: Tuning::default(),
            current: Tuning::default(),
            channel_gain: [1.0; 2],
            // Retain the existing glide time at 48 kHz and scale it in seconds at other rates.
            glide_rate: (1.0 - 0.92_f64.powf(48_000.0 / rate as f64)) as f32,
            until_update: 0,
        }
    }

    fn reset(&mut self) {
        self.states.fill(FilterState::default());
        self.width.state = FilterState::default();
        self.limiter.envelope = 1.0;
        self.until_update = 0;
    }

    fn tune(&mut self, tuning: Tuning, limit: bool, reset: bool) {
        self.target = tuning;
        if self.limiter.enabled != limit {
            self.limiter.envelope = 1.0;
        }
        self.limiter.enabled = limit;
        if reset {
            self.reset();
            let previous = self.current;
            self.current = tuning;
            self.update(previous, true);
        }
    }

    fn update(&mut self, previous: Tuning, force: bool) {
        self.active_count = 0;
        for slot in 0..SLOTS {
            let gain = self.current.gains[slot];
            let log_q = self.current.log_q[slot];
            if gain.abs() >= GAIN_FLOOR_DB {
                if force || !self.active[slot] || gain != previous.gains[slot] || log_q != previous.log_q[slot] {
                    self.filters[slot] = Filter::new(self.layout[slot], gain, log_q);
                }
                self.active_slots[self.active_count] = slot;
                self.active_count += 1;
                self.active[slot] = true;
            } else if self.active[slot] {
                let first = slot * self.channels;
                self.states[first..first + self.channels].fill(FilterState::default());
                self.active[slot] = false;
            }
        }
        let preamp = 10.0_f64.powf((self.current.preamp / 20.0) as f64) as f32;
        self.channel_gain = if self.channels == 2 {
            [preamp * (1.0 - self.current.balance).min(1.0), preamp * (1.0 + self.current.balance).min(1.0)]
        } else {
            [preamp; 2]
        };
        self.width.scale = 1.0 / (1.0 + (self.current.width - 1.0) * 0.16).sqrt();
    }

    fn prepare_block(&mut self) {
        if self.current != self.target {
            let previous = self.current;
            self.current.glide(self.target, self.glide_rate);
            if self.current != previous {
                self.update(previous, false);
            }
        }
        self.until_update = BLOCK_FRAMES;
    }

    unsafe fn process<const FLOAT_PCM: bool>(
        &mut self, input: *const u8, output: *mut u8, frames: usize,
    ) {
        let width = if FLOAT_PCM { 4 } else { 2 };
        let channels = self.channels;
        let mut offset = 0;
        while offset < frames {
            if self.until_update == 0 { self.prepare_block(); }
            let frames_in_block = self.until_update.min(frames - offset);
            let samples = &mut self.scratch[..frames_in_block * channels];
            let byte_offset = offset * channels * width;
            for (i, sample) in samples.iter_mut().enumerate() {
                let ptr = unsafe { input.add(byte_offset + i * width) };
                *sample = if FLOAT_PCM {
                    let value = unsafe { ptr::read_unaligned(ptr.cast::<f32>()) };
                    if value.is_finite() { value } else { 0.0 }
                } else {
                    (unsafe { ptr::read_unaligned(ptr.cast::<i16>()) }) as f32 * (1.0 / 32_768.0)
                };
            }

            for &slot in &self.active_slots[..self.active_count] {
                let first = slot * channels;
                let states = &mut self.states[first..first + channels];
                self.filters[slot].process(samples, states);
            }
            let widen = channels == 2 && (self.current.width - 1.0).abs() > WIDTH_TOLERANCE;
            for frame in samples.chunks_exact_mut(channels) {
                if widen { self.width.apply(frame, self.current.width); }
                let mut peak = 0.0_f32;
                for (i, sample) in frame.iter_mut().enumerate() {
                    *sample *= self.channel_gain[if channels == 2 { i } else { 0 }];
                    peak = peak.max(sample.abs());
                }
                let gain = self.limiter.gain(peak);
                for sample in frame { *sample = soft_clamp(*sample * gain); }
            }
            for (i, &sample) in samples.iter().enumerate() {
                let ptr = unsafe { output.add(byte_offset + i * width) };
                if FLOAT_PCM {
                    unsafe { ptr::write_unaligned(ptr.cast::<f32>(), sample) };
                } else {
                    let pcm = (((sample * 32_767.0) as f64 + 0.5).floor()) as i16;
                    unsafe { ptr::write_unaligned(ptr.cast::<i16>(), pcm) };
                }
            }

            self.until_update -= frames_in_block;
            if self.until_update == 0 {
                for &slot in &self.active_slots[..self.active_count] {
                    let first = slot * channels;
                    for state in &mut self.states[first..first + channels] { state.clear_denormals(); }
                }
                self.width.state.clear_denormals();
            }
            offset += frames_in_block;
        }
    }
}

#[inline]
fn soft_clamp(sample: f32) -> f32 {
    if !sample.is_finite() { return 0.0; }
    let magnitude = sample.abs();
    if magnitude <= CEILING { return sample; }
    let over = (magnitude - CEILING) / 0.04;
    (CEILING + 0.04 * (over / (1.0 + over))).copysign(sample)
}

#[no_mangle]
pub unsafe extern "C" fn soundly_eq_create(
    sample_rate: u32, channels: usize, frequencies: *const f32, kinds: *const i32,
) -> *mut Equalizer {
    if !(1_000..=768_000).contains(&sample_rate) || !(1..=32).contains(&channels)
        || frequencies.is_null() || kinds.is_null()
    {
        return ptr::null_mut();
    }
    let frequencies = unsafe { slice::from_raw_parts(frequencies, SLOTS) };
    let kinds = unsafe { slice::from_raw_parts(kinds, SLOTS) };
    if kinds.iter().any(|kind| !(0..=2).contains(kind)) || frequencies.iter().any(|hz| !hz.is_finite() || *hz <= 0.0) {
        return ptr::null_mut();
    }
    let rate = sample_rate as f32;
    let layout = std::array::from_fn(|i| {
        let cutoff = frequencies[i].clamp(10.0, rate * 0.45);
        let base = ((PI * cutoff / rate) as f64).tan() as f32;
        let kind = match kinds[i] { 0 => FilterKind::Bell, 1 => FilterKind::LowShelf, _ => FilterKind::HighShelf };
        FilterSpec { base, kind }
    });
    Box::into_raw(Box::new(Equalizer::new(sample_rate, channels, layout)))
}

#[no_mangle]
pub unsafe extern "C" fn soundly_eq_destroy(engine: *mut Equalizer) {
    if !engine.is_null() {
        drop(unsafe { Box::from_raw(engine) });
    }
}

#[no_mangle]
pub unsafe extern "C" fn soundly_eq_tune(
    engine: *mut Equalizer, gains: *const f32, qs: *const f32,
    preamp: f32, width: f32, balance: f32, limit: bool, reset: bool,
) {
    if gains.is_null() || qs.is_null() {
        return;
    }
    if let Some(engine) = unsafe { engine.as_mut() } {
        let valid = |v: f32, fallback: f32| if v.is_finite() { v } else { fallback };
        let gains = unsafe { slice::from_raw_parts(gains, SLOTS) };
        let qs = unsafe { slice::from_raw_parts(qs, SLOTS) };
        let tuning = Tuning {
            gains: std::array::from_fn(|i| valid(gains[i], 0.0).clamp(-24.0, 24.0)),
            log_q: std::array::from_fn(|i| valid(qs[i], 0.707).clamp(0.05, 30.0).ln()),
            preamp: valid(preamp, 0.0).clamp(-24.0, 24.0),
            width: valid(width, 1.0).clamp(0.0, 2.0),
            balance: valid(balance, 0.0).clamp(-1.0, 1.0),
        };
        engine.tune(tuning, limit, reset);
    }
}

// 0 = unavailable, 1 = rendered, 2 = settled bypass. Input and output may alias.
#[no_mangle]
pub unsafe extern "C" fn soundly_eq_process(
    engine: *mut Equalizer, input: *const u8, output: *mut u8, frames: usize,
    channels: usize, float_pcm: bool,
) -> i32 {
    let Some(engine) = (unsafe { engine.as_mut() }) else { return 0; };
    if input.is_null() || output.is_null() || frames == 0 || channels != engine.channels {
        return 0;
    }
    if engine.target.flat() && engine.current.near(engine.target) {
        engine.tune(engine.target, engine.limiter.enabled, true);
        return 2;
    }
    if float_pcm {
        unsafe { engine.process::<true>(input, output, frames) };
    } else {
        unsafe { engine.process::<false>(input, output, frames) };
    }
    1
}

