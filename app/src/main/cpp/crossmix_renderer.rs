use std::{f64::consts::TAU, mem::size_of, ptr};

use crate::crossmix_filters::{advance, twice_high, Isolator, Reverb, Stereo, Svf, BUTTERWORTH_Q, DENORMAL};

const BLOCK_FRAMES: usize = 32;
const LIVE: u8 = 0;
const LOOP: u8 = 1;
const SPIN_BACK: u8 = 2;
const TAPE_STOP: u8 = 3;

const INCOMING: u32 = 1;
const AUDITION: u32 = 2;
const FINISHING: u32 = 4;
const FADING_OUT: u32 = 8;

#[repr(C)]
#[derive(Clone, Copy)]
struct Block {
    beat: f32,
    gain: f32,
    low_hz: f32,
    high_hz: f32,
    resonance: f32,
    low_band: f32,
    mid_band: f32,
    high_band: f32,
    bass_cut: f32,
    vocal_pocket: f32,
    vocal_solo: f32,
    echo_send: f32,
    echo_beats: f32,
    echo_feedback: f32,
    echo_tone: f32,
    ping_pong: f32,
    spiral_mix: f32,
    reverb_send: f32,
    reverb_size: f32,
    reverb_freeze: f32,
    gate_depth: f32,
    gate_division: f32,
    gate_duty: f32,
    flanger_mix: f32,
    flanger_rate: f32,
    crush: f32,
    warmth: f32,
    pan: f32,
    width: f32,
    noise: f32,
    noise_hz: f32,
    deck: f32,
    deck_amount: f32,
    deck_mark: f32,
}

const _: () = assert!(size_of::<Block>() == 34 * size_of::<f32>());

struct Timing {
    media_beat_ms: f64,
    musical_beat_ms: f64,
    target_delay_frames: f64,
    flags: u32,
}

#[derive(Default)]
struct Deck {
    mode: u8,
    read_head: f64,
    speed: f64,
    loop_start: f64,
    loop_frames: f64,
    loop_mark: f32,
    fade: f32,
}

impl Deck {
    fn update(&mut self, params: Block, live: f64, length: usize, beat_frames: f64, timing: &Timing) {
        let mode = params.deck as u8;
        if self.mode != mode {
            self.mode = mode;
            self.read_head = live;
            self.fade = 0.0;
            self.loop_mark = f32::NAN;
        }
        match mode {
            LOOP if params.deck_mark != self.loop_mark => {
                let beats_back = (params.beat - params.deck_mark).max(0.0) as f64
                    * timing.media_beat_ms / timing.musical_beat_ms;
                self.loop_start = live - beats_back * beat_frames;
                self.read_head = live;
                self.loop_frames = (params.deck_amount as f64 * beat_frames).clamp(64.0, length as f64 * 0.5);
                self.loop_mark = params.deck_mark;
            }
            SPIN_BACK => {
                let amount = 1.0 - params.deck_amount as f64;
                self.speed = -(3.2 * amount * amount + 0.02);
            }
            TAPE_STOP => {
                let amount = params.deck_amount as f64;
                self.speed = (1.0 - amount * amount.sqrt()).max(0.0);
            }
            _ => {}
        }
    }

    #[inline]
    fn read(&mut self, history: &[Stereo], write_head: i64, delay: f64, rate: f32, dry: Stereo) -> Stereo {
        let live = (write_head - 1) as f64;
        let sample = match self.mode {
            LIVE if delay > 0.01 => read_history(history, live - delay),
            LOOP => {
                let offset = (self.read_head - self.loop_start).rem_euclid(self.loop_frames);
                let sample = read_history(history, self.loop_start + offset);
                self.read_head += 1.0;
                let seam = 0.004 * rate as f64;
                if offset <= self.loop_frames - seam {
                    sample
                } else {
                    let over = offset - (self.loop_frames - seam);
                    let t = (over / seam) as f32;
                    let head = read_history(history, self.loop_start + over);
                    std::array::from_fn(|ch| sample[ch] * (1.0 - t) + head[ch] * t)
                }
            }
            SPIN_BACK | TAPE_STOP => {
                let sample = read_history(history, self.read_head);
                self.read_head = (self.read_head + self.speed).clamp(live + 9.0 - history.len() as f64, live);
                sample
            }
            _ => dry,
        };
        if self.fade >= 1.0 {
            return sample;
        }
        let output = blend(dry, sample, self.fade);
        self.fade = (self.fade + 1.0 / (0.004 * rate)).min(1.0);
        output
    }
}

struct DelayLine {
    samples: Vec<Stereo>,
    cursor: usize,
}

impl DelayLine {
    fn new(length: usize) -> Self {
        Self { samples: vec![[0.0; 2]; length], cursor: 0 }
    }

    fn clear(&mut self) {
        self.samples.fill([0.0; 2]);
        self.cursor = 0;
    }

    #[inline]
    fn push(&mut self, sample: Stereo) {
        self.samples[self.cursor] = sample;
        self.cursor = advance(self.cursor, self.samples.len());
    }

    #[inline]
    fn read<const CH: usize>(&self, delay: f64) -> f32 {
        let p = self.cursor as f64 - delay;
        let p = if p < 0.0 { p + self.samples.len() as f64 } else { p };
        let base = p as usize;
        let index = if base >= self.samples.len() { base - self.samples.len() } else { base };
        let frac = (p - base as f64) as f32;
        let first = self.samples[index][CH];
        first + (self.samples[advance(index, self.samples.len())][CH] - first) * frac
    }
}

#[derive(Default)]
struct Smoothed {
    gain: f32,
    bands: [f32; 3],
    vocal_pocket: f32,
    vocal_solo: f32,
    echo: f32,
    reverb: f32,
    spiral: f32,
    warmth: f32,
    flanger: f32,
    crush: f32,
    width: f32,
    noise: f32,
    pan: f32,
}

impl Smoothed {
    fn new(p: Block, pan: f32) -> Self {
        Self {
            gain: p.gain,
            bands: [p.low_band, p.mid_band, p.high_band],
            vocal_pocket: p.vocal_pocket,
            vocal_solo: p.vocal_solo,
            echo: p.echo_send,
            reverb: p.reverb_send,
            spiral: p.spiral_mix,
            warmth: p.warmth,
            flanger: p.flanger_mix,
            crush: p.crush,
            width: p.width,
            noise: p.noise,
            pan,
        }
    }

    #[inline]
    fn toward(&mut self, target: &Self, inv: f32) {
        let move_to = |value: &mut f32, goal| *value += (goal - *value) * inv * 4.0;
        move_to(&mut self.gain, target.gain);
        for ch in 0..3 {
            move_to(&mut self.bands[ch], target.bands[ch]);
        }
        move_to(&mut self.vocal_pocket, target.vocal_pocket);
        move_to(&mut self.vocal_solo, target.vocal_solo);
        move_to(&mut self.echo, target.echo);
        move_to(&mut self.reverb, target.reverb);
        move_to(&mut self.spiral, target.spiral);
        move_to(&mut self.warmth, target.warmth);
        move_to(&mut self.flanger, target.flanger);
        move_to(&mut self.crush, target.crush);
        move_to(&mut self.width, target.width);
        move_to(&mut self.noise, target.noise);
        move_to(&mut self.pan, target.pan);
    }

    fn has_effects(&self) -> bool {
        self.bands != [1.0; 3] || self.vocal_pocket != 0.0 || self.vocal_solo != 0.0
            || self.echo != 0.0 || self.reverb != 0.0 || self.spiral != 0.0 || self.warmth != 0.0
            || self.flanger != 0.0 || self.crush != 0.0 || self.width != 1.0
            || self.noise != 0.0 || self.pan != 0.0
    }
}

pub struct Renderer {
    rate: f32,
    history: Vec<Stereo>,
    write_head: i64,
    deck: Deck,
    echo: DelayLine,
    echo_tone: Stereo,
    echo_low: Stereo,
    spiral_phase: f64,
    flanger: DelayLine,
    flanger_phase: f64,
    reverb: Reverb,
    hpf: Svf<2>,
    lpf: Svf<2>,
    isolator: Isolator,
    vocal_low: Svf<1>,
    vocal_high: Svf<1>,
    bass_cut: [Svf<2>; 2],
    bass_cut_on: bool,
    bass_cut_mix: f32,
    noise_filter: Svf<1>,
    noise_seed: u32,
    crush_hold: Stereo,
    crush_counter: f32,
    gate_level: f32,
    fade: f32,
    finish: f32,
    delay_frames: f64,
    smoothed: Smoothed,
    started: bool,
}

impl Renderer {
    fn new(rate: u32) -> Self {
        let history_capacity = (rate as usize * 8 + 1).next_power_of_two();
        let rate = rate as f32;
        let mut vocal_low = Svf::default();
        vocal_low.set(240.0, BUTTERWORTH_Q, rate);
        let mut vocal_high = Svf::default();
        vocal_high.set(4_400.0, BUTTERWORTH_Q, rate);
        Self {
            rate,
            history: vec![[0.0; 2]; history_capacity],
            write_head: 0,
            deck: Deck { fade: 1.0, loop_mark: f32::NAN, ..Deck::default() },
            echo: DelayLine::new((rate * 2.5) as usize),
            echo_tone: [0.0; 2],
            echo_low: [0.0; 2],
            spiral_phase: 0.0,
            flanger: DelayLine::new((rate * 0.02) as usize + 4),
            flanger_phase: 0.0,
            reverb: Reverb::new(rate),
            hpf: Svf::default(),
            lpf: Svf::default(),
            isolator: Isolator::new(rate),
            vocal_low,
            vocal_high,
            bass_cut: [Svf::default(); 2],
            bass_cut_on: false,
            bass_cut_mix: 0.0,
            noise_filter: Svf::default(),
            noise_seed: 0x2545F491,
            crush_hold: [0.0; 2],
            crush_counter: 0.0,
            gate_level: 1.0,
            fade: 1.0,
            finish: 0.0,
            delay_frames: 0.0,
            smoothed: Smoothed::default(),
            started: false,
        }
    }

    fn clear(&mut self) {
        // A newly written ring behaves as zero-filled until all positions have been written.
        // Clearing also prevents old audio coming back through a loop after a seek.
        self.history.fill([0.0; 2]);
        self.write_head = 0;
        self.deck.mode = LIVE;
        self.deck.fade = 1.0;
        self.deck.loop_mark = f32::NAN;
        self.echo.clear();
        self.echo_tone = [0.0; 2];
        self.echo_low = [0.0; 2];
        self.spiral_phase = 0.0;
        self.flanger.clear();
        self.reverb.clear();
        self.hpf.clear();
        self.lpf.clear();
        self.isolator.clear();
        self.vocal_low.clear();
        self.vocal_high.clear();
        self.clear_bass_cut();
        self.noise_filter.clear();
        self.gate_level = 1.0;
        self.fade = 1.0;
        self.finish = 0.0;
        self.delay_frames = 0.0;
        self.started = false;
    }

    fn clear_bass_cut(&mut self) {
        self.bass_cut_on = false;
        self.bass_cut_mix = 0.0;
        self.bass_cut.iter_mut().for_each(Svf::clear);
    }

    fn tails_quiet(&self) -> bool {
        !self.reverb.ringing() && self.echo_tone.iter().all(|sample| sample.abs() < 1e-6)
    }

    #[inline]
    fn capture(&mut self, dry: Stereo) {
        let cursor = self.write_head as usize & (self.history.len() - 1);
        self.history[cursor] = dry;
        self.write_head += 1;
    }

    // The two PCM pointers may be identical. A complete frame is read before any sample is written.
    unsafe fn block<const PCM: u8, const CH: usize>(
        &mut self, input: *const u8, output: *mut u8, frames: usize, p: Block, timing: &Timing,
    ) {
        let stride = pcm_bytes(PCM) * CH;
        let rate = self.rate;
        let inv = 1.0 / frames as f32;
        let beat_frames = timing.musical_beat_ms * rate as f64 / 1_000.0;
        let target = Smoothed::new(p, p.pan);
        if !self.started {
            self.smoothed = Smoothed::new(p, self.smoothed.pan);
            self.started = true;
        }
        let incoming = timing.flags & INCOMING != 0;
        let finishing = timing.flags & FINISHING != 0;
        let restore_dry = finishing && timing.flags & (INCOMING | AUDITION) != 0;
        let fading_out = timing.flags & FADING_OUT != 0;
        if incoming && p.beat < 0.0 && self.smoothed.gain < 0.001 && p.gain < 0.001 {
            self.delay_frames = timing.target_delay_frames;
        }

        if p.deck == LIVE as f32 && self.deck.mode == LIVE && self.deck.fade >= 1.0
            && !target.has_effects() && !self.smoothed.has_effects()
            && p.low_hz <= 21.0 && p.high_hz >= 19_000.0 && p.bass_cut <= 0.001
            && !self.bass_cut_on && p.gate_depth <= 0.001 && self.tails_quiet()
            && self.delay_frames == 0.0 && timing.target_delay_frames == 0.0
            && !restore_dry && !fading_out
        {
            for i in 0..frames {
                let dry = unsafe { read_frame::<PCM, CH>(input.add(i * stride)) };
                self.capture(dry);
                self.smoothed.gain += (p.gain - self.smoothed.gain) * inv * 4.0;
                let wet = dry.map(|x| limit(x * self.smoothed.gain));
                let wet = self.finite_or_clear(wet);
                unsafe { write_frame::<PCM, CH>(output.add(i * stride), wet) };
            }
            return;
        }

        let high_pass = p.low_hz > 21.0;
        let low_pass = p.high_hz < 19_000.0;
        if high_pass {
            self.hpf.set(p.low_hz, p.resonance, rate);
        }
        if low_pass {
            self.lpf.set(p.high_hz, p.resonance, rate);
        }
        let isolate = target.bands != [1.0; 3] || self.smoothed.bands != [1.0; 3];
        let vocal_fx = CH == 2 && (target.vocal_pocket > 0.001 || self.smoothed.vocal_pocket > 0.001
            || target.vocal_solo > 0.001 || self.smoothed.vocal_solo > 0.001);

        let bass_cut_wanted = p.bass_cut > 0.001;
        self.bass_cut_on |= bass_cut_wanted;
        let bass_cut_step = 1.0 / (0.03 * rate);
        if self.bass_cut_on {
            let hz = 20.0 * 10.0_f32.powf(p.bass_cut.clamp(0.0, 1.0));
            self.bass_cut[0].set(hz, 0.5412, rate);
            self.bass_cut[1].set(hz, 1.3066, rate);
        }
        if p.noise > 0.0 || self.smoothed.noise > 0.0001 {
            self.noise_filter.set(p.noise_hz, 1.6, rate);
        }
        let echo_length = self.echo.samples.len() as f64;
        let echo_frames = (p.echo_beats as f64 * beat_frames).clamp(32.0, echo_length - 4.0);
        let feedback = p.echo_feedback.clamp(0.0, 0.92);
        let tone = 0.08 + 0.85 * p.echo_tone;
        self.reverb.configure(p.reverb_size, p.reverb_freeze);

        let gate_on = p.gate_depth > 0.001 && !p.beat.is_nan();
        let gate_edge = 1.0 / (0.002 * rate);
        let steps_per_frame = p.gate_division / beat_frames as f32;
        let mut gate_phase = if gate_on {
            let phase = (p.beat as f64 * timing.media_beat_ms / timing.musical_beat_ms) as f32 * p.gate_division;
            phase - phase.floor()
        } else {
            0.0
        };
        self.deck.update(p, (self.write_head - 1) as f64, self.history.len(), beat_frames, timing);
        let quiet = 1.0 - self.smoothed.gain.clamp(0.0, 1.0);
        let max_delay_glide = if finishing { 0.015 } else { 0.0035 + 0.02 * (quiet * quiet * quiet) as f64 };
        let crush_step = 1.0 + p.crush * 15.0;
        let crush_levels = 65_536.0 / (1 << ((p.crush * 11.0) as i32).clamp(0, 11)) as f32;

        for i in 0..frames {
            let dry = unsafe { read_frame::<PCM, CH>(input.add(i * stride)) };
            self.capture(dry);
            self.delay_frames += (timing.target_delay_frames - self.delay_frames).clamp(-max_delay_glide, max_delay_glide);
            let plain = self.deck.read(&self.history, self.write_head, self.delay_frames, rate, dry);
            self.smoothed.toward(&target, inv);

            let mut sample = plain;
            if isolate {
                sample = self.isolator.process(sample, self.smoothed.bands);
            }
            if vocal_fx {
                sample = self.vocal_effect(sample);
            }
            if high_pass {
                sample = self.hpf.high(sample);
            }
            if low_pass {
                sample = self.lpf.low(sample);
            }
            if self.bass_cut_on {
                self.bass_cut_mix = if bass_cut_wanted {
                    (self.bass_cut_mix + bass_cut_step).min(1.0)
                } else {
                    (self.bass_cut_mix - bass_cut_step).max(0.0)
                };
                sample = blend(sample, twice_high(&mut self.bass_cut, sample), self.bass_cut_mix);
            }
            if self.smoothed.flanger > 0.001 {
                sample = self.flange(sample, p.flanger_rate);
            }
            if self.smoothed.warmth > 0.001 {
                let warmth = self.smoothed.warmth;
                let drive = 1.0 + warmth * 1.8;
                let warm = sample.map(|x| saturate(x * drive) / (1.0 + warmth * 0.35));
                sample = blend(sample, warm, warmth);
            }
            if self.smoothed.crush > 0.001 {
                self.crush_counter += 1.0;
                if self.crush_counter >= crush_step {
                    self.crush_counter -= crush_step;
                    self.crush_hold = sample.map(|x| round_pcm(x * crush_levels) / crush_levels);
                }
                sample = blend(sample, self.crush_hold, self.smoothed.crush);
            }

            let gate = if gate_on {
                gate_phase += steps_per_frame;
                if gate_phase >= 1.0 {
                    gate_phase -= gate_phase.floor();
                }
                let target = if gate_phase < p.gate_duty { 1.0 } else { 1.0 - p.gate_depth };
                self.gate_level += (target - self.gate_level).clamp(-gate_edge, gate_edge);
                self.gate_level
            } else {
                1.0
            };
            let mut wet = sample.map(|x| x * self.smoothed.gain * gate);
            if self.smoothed.echo > 0.0005 || self.echo_tone.iter().any(|x| x.abs() > 1e-6) {
                let echo = self.echo_effect(sample, echo_frames, tone, feedback, p.ping_pong != 0.0);
                wet = std::array::from_fn(|ch| wet[ch] + echo[ch]);
            }
            if self.smoothed.reverb > 0.0005 || self.reverb.ringing() {
                let reverb = self.reverb.process(sample.map(|x| x * self.smoothed.reverb));
                wet = std::array::from_fn(|ch| wet[ch] + reverb[ch]);
            }
            if self.smoothed.noise > 0.0001 {
                self.noise_seed = self.noise_seed.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
                let white = (self.noise_seed >> 9) as f32 * (1.0 / 4_194_304.0) - 1.0;
                let noise = self.noise_filter.band([white])[0] * self.smoothed.noise;
                wet = wet.map(|x| x + noise);
            }
            if self.smoothed.width != 1.0 {
                let mid = (wet[0] + wet[1]) * 0.5;
                let side = (wet[0] - wet[1]) * 0.5 * self.smoothed.width;
                wet = [mid + side, mid - side];
            }
            if self.smoothed.pan.abs() > 0.001 {
                let angle = (self.smoothed.pan + 1.0) * std::f32::consts::FRAC_PI_4;
                let (sin, cos) = angle.sin_cos();
                wet[0] *= cos * std::f32::consts::SQRT_2;
                wet[1] *= sin * std::f32::consts::SQRT_2;
            }
            if restore_dry {
                self.finish = (self.finish + 1.0 / (0.05 * rate)).min(1.0);
                wet = blend(wet, plain, self.finish);
            }
            if fading_out {
                self.fade = (self.fade - 1.0 / (0.06 * rate)).max(0.0);
                wet = wet.map(|x| x * self.fade);
            }
            let wet = self.finite_or_clear(wet.map(limit));
            unsafe { write_frame::<PCM, CH>(output.add(i * stride), wet) };
        }
        if self.bass_cut_on && !bass_cut_wanted && self.bass_cut_mix <= 0.0 {
            self.clear_bass_cut();
        }
    }

    #[inline]
    fn finite_or_clear(&mut self, wet: Stereo) -> Stereo {
        if wet[0].is_finite() && wet[1].is_finite() {
            wet
        } else {
            self.clear();
            [0.0; 2]
        }
    }

    #[inline]
    fn vocal_effect(&mut self, sample: Stereo) -> Stereo {
        let mid = (sample[0] + sample[1]) * 0.5;
        let mut side = (sample[0] - sample[1]) * 0.5;
        let mut low = self.vocal_low.low([mid])[0];
        let upper = mid - low;
        let mut voice = self.vocal_high.low([upper])[0];
        let mut air = upper - voice;
        if self.smoothed.vocal_pocket > 0.001 {
            let amount = self.smoothed.vocal_pocket.clamp(0.0, 1.0);
            voice *= 1.0 - 0.86 * amount;
            air *= 1.0 - 0.35 * amount;
            side *= 1.0 + 0.12 * amount;
        }
        if self.smoothed.vocal_solo > 0.001 {
            let amount = self.smoothed.vocal_solo.clamp(0.0, 1.0);
            low *= 1.0 - 0.82 * amount;
            side *= 1.0 - 0.72 * amount;
            voice *= 1.0 + 0.14 * amount;
        }
        let new_mid = low + voice + air;
        [new_mid + side, new_mid - side]
    }

    #[inline]
    fn flange(&mut self, sample: Stereo, hz: f32) -> Stereo {
        self.flanger_phase += (hz / self.rate) as f64;
        if self.flanger_phase >= 1.0 {
            self.flanger_phase -= 1.0;
        }
        let delay = (0.0006 + 0.0042 * (0.5 + 0.5 * (TAU * self.flanger_phase).sin())) * self.rate as f64;
        let wet = [self.flanger.read::<0>(delay), self.flanger.read::<1>(delay - 0.0007 * self.rate as f64)];
        self.flanger.push(std::array::from_fn(|ch| sample[ch] + wet[ch] * 0.55));
        std::array::from_fn(|ch| sample[ch] + (wet[ch] - sample[ch]) * self.smoothed.flanger * 0.5)
    }

    #[inline]
    fn echo_effect(&mut self, send: Stereo, frames: f64, tone: f32, feedback: f32, ping_pong: bool) -> Stereo {
        let modulation = if self.smoothed.spiral > 0.001 {
            self.spiral_phase += 1.4 / self.rate as f64;
            if self.spiral_phase >= 1.0 {
                self.spiral_phase -= 1.0;
            }
            (TAU * self.spiral_phase).sin() * (0.006 * self.rate as f64 * self.smoothed.spiral as f64)
        } else {
            0.0
        };
        let delay = (frames + modulation).clamp(16.0, self.echo.samples.len() as f64 - 3.0);
        let echoes = [self.echo.read::<0>(delay), self.echo.read::<1>(delay)];
        let wet: Stereo = std::array::from_fn(|ch| {
            self.echo_tone[ch] += tone * (echoes[ch] - self.echo_tone[ch]);
            self.echo_low[ch] += 0.022 * (self.echo_tone[ch] - self.echo_low[ch]);
            saturate(self.echo_tone[ch] - self.echo_low[ch])
        });
        self.echo.push(std::array::from_fn(|ch| {
            let source = if ping_pong { 1 - ch } else { ch };
            send[source] * self.smoothed.echo + wet[source] * feedback + DENORMAL
        }));
        wet
    }
}

#[inline]
fn blend(start: Stereo, end: Stereo, amount: f32) -> Stereo {
    std::array::from_fn(|ch| start[ch] + (end[ch] - start[ch]) * amount)
}

#[inline]
fn read_history(history: &[Stereo], position: f64) -> Stereo {
    let base = position.floor();
    let f = (position - base) as f32;
    let i = base as i64;
    let mask = history.len() - 1;
    let [a, b, c, d] = [-1, 0, 1, 2].map(|offset| history[(i + offset) as usize & mask]);
    std::array::from_fn(|ch| {
        let c1 = 0.5 * (c[ch] - a[ch]);
        let c2 = a[ch] - 2.5 * b[ch] + 2.0 * c[ch] - 0.5 * d[ch];
        let c3 = 0.5 * (d[ch] - a[ch]) + 1.5 * (b[ch] - c[ch]);
        ((c3 * f + c2) * f + c1) * f + b[ch]
    })
}

#[inline]
fn limit(x: f32) -> f32 {
    const KNEE: f32 = 0.89;
    let magnitude = x.abs();
    if magnitude <= KNEE {
        return x;
    }
    let over = (magnitude - KNEE) / (1.0 - KNEE);
    (KNEE + (1.0 - KNEE) * (over / (1.0 + over))).copysign(x)
}

#[inline]
fn saturate(x: f32) -> f32 {
    x / (1.0 + 0.32 * x.abs())
}

#[inline]
fn round_pcm(x: f32) -> f32 {
    // Kotlin's roundToInt chooses the value toward +infinity on a tie.
    (x as f64 + 0.5).floor() as f32
}

const fn pcm_bytes(pcm: u8) -> usize {
    match pcm {
        0 => 2,
        1 => 3,
        _ => 4,
    }
}

#[inline]
unsafe fn read_frame<const PCM: u8, const CH: usize>(input: *const u8) -> Stereo {
    let left = unsafe { read_sample::<PCM>(input) };
    let right = if CH == 2 {
        unsafe { read_sample::<PCM>(input.add(pcm_bytes(PCM))) }
    } else {
        left
    };
    [left, right]
}

#[inline]
unsafe fn read_sample<const PCM: u8>(input: *const u8) -> f32 {
    unsafe {
        match PCM {
            0 => ptr::read_unaligned(input.cast::<i16>()) as f32 / 32_768.0,
            1 => {
                let value = i32::from_le_bytes([*input, *input.add(1), *input.add(2), 0]);
                ((value << 8) >> 8) as f32 / 8_388_608.0
            }
            2 => ptr::read_unaligned(input.cast::<i32>()) as f32 / 2_147_483_648.0,
            _ => ptr::read_unaligned(input.cast::<f32>()),
        }
    }
}

#[inline]
unsafe fn write_frame<const PCM: u8, const CH: usize>(output: *mut u8, sample: Stereo) {
    unsafe {
        write_sample::<PCM>(output, sample[0]);
        if CH == 2 {
            write_sample::<PCM>(output.add(pcm_bytes(PCM)), sample[1]);
        }
    }
}

#[inline]
unsafe fn write_sample<const PCM: u8>(output: *mut u8, sample: f32) {
    let value = sample.clamp(-1.0, 1.0);
    unsafe {
        match PCM {
            0 => ptr::write_unaligned(output.cast::<i16>(), round_pcm(value * 32_767.0) as i16),
            1 => {
                let bytes = (round_pcm(value * 8_388_607.0) as i32).to_le_bytes();
                ptr::copy_nonoverlapping(bytes.as_ptr(), output, 3);
            }
            2 => ptr::write_unaligned(output.cast::<i32>(), (value as f64 * 2_147_483_647.0) as i32),
            _ => ptr::write_unaligned(output.cast::<f32>(), value),
        }
    }
}

#[no_mangle]
pub extern "C" fn crossmix_create(rate: u32) -> *mut Renderer {
    if !(1_000..=768_000).contains(&rate) {
        return ptr::null_mut();
    }
    Box::into_raw(Box::new(Renderer::new(rate)))
}

#[no_mangle]
pub unsafe extern "C" fn crossmix_destroy(renderer: *mut Renderer) {
    if !renderer.is_null() {
        drop(unsafe { Box::from_raw(renderer) });
    }
}

#[no_mangle]
pub unsafe extern "C" fn crossmix_reset(renderer: *mut Renderer) {
    if let Some(renderer) = unsafe { renderer.as_mut() } {
        renderer.clear();
    }
}

#[no_mangle]
pub unsafe extern "C" fn crossmix_render(
    renderer: *mut Renderer,
    input: *const u8,
    output: *mut u8,
    frames: usize,
    channels: u8,
    pcm: u8,
    controls: *mut u8,
    controls_len: usize,
    media_beat_ms: f64,
    musical_beat_ms: f64,
    target_delay_ms: f64,
    flags: u32,
) -> f64 {
    let Some(renderer) = (unsafe { renderer.as_mut() }) else {
        return f64::NAN;
    };
    if input.is_null() || output.is_null() || controls.is_null() || frames == 0
        || !(1..=2).contains(&channels) || pcm > 3
        || !media_beat_ms.is_finite() || media_beat_ms <= 0.0
        || !musical_beat_ms.is_finite() || musical_beat_ms <= 0.0 || !target_delay_ms.is_finite()
    {
        return f64::NAN;
    }
    let blocks = frames.div_ceil(BLOCK_FRAMES);
    let header = size_of::<u32>();
    if controls_len < header || blocks > (controls_len - header) / size_of::<Block>() {
        return f64::NAN;
    }
    let timing = Timing {
        media_beat_ms,
        musical_beat_ms,
        target_delay_frames: target_delay_ms * renderer.rate as f64 / 1_000.0,
        flags,
    };
    let stride = pcm_bytes(pcm) * channels as usize;
    for index in 0..blocks {
        let position = index * BLOCK_FRAMES;
        let count = (frames - position).min(BLOCK_FRAMES);
        unsafe {
            let block = ptr::read_unaligned(controls.add(header + index * size_of::<Block>()).cast::<Block>());
            let source = input.add(position * stride);
            let destination = output.add(position * stride);
            match (pcm, channels) {
                (0, 1) => renderer.block::<0, 1>(source, destination, count, block, &timing),
                (0, _) => renderer.block::<0, 2>(source, destination, count, block, &timing),
                (1, 1) => renderer.block::<1, 1>(source, destination, count, block, &timing),
                (1, _) => renderer.block::<1, 2>(source, destination, count, block, &timing),
                (2, 1) => renderer.block::<2, 1>(source, destination, count, block, &timing),
                (2, _) => renderer.block::<2, 2>(source, destination, count, block, &timing),
                (_, 1) => renderer.block::<3, 1>(source, destination, count, block, &timing),
                (_, _) => renderer.block::<3, 2>(source, destination, count, block, &timing),
            }
        }
    }
    let status = u32::from(renderer.tails_quiet()) | (u32::from(renderer.finish >= 1.0) << 1);
    unsafe { ptr::write_unaligned(controls.cast::<u32>(), status) };
    renderer.delay_frames * 1_000.0 / renderer.rate as f64
}

