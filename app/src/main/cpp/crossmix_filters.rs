// Stateful filters used by the Crossmix PCM renderer.
// Stereo lanes share coefficients and delay indices while retaining independent samples.

pub type Stereo = [f32; 2];
pub const DENORMAL: f32 = 1e-20;
pub const BUTTERWORTH_Q: f32 = std::f32::consts::FRAC_1_SQRT_2;

#[derive(Clone, Copy)]
pub struct Svf<const N: usize> {
    k: f32,
    a1: f32,
    a2: f32,
    a3: f32,
    ic1: [f32; N],
    ic2: [f32; N],
}

impl<const N: usize> Default for Svf<N> {
    fn default() -> Self {
        Self { k: 0.0, a1: 0.0, a2: 0.0, a3: 0.0, ic1: [0.0; N], ic2: [0.0; N] }
    }
}

impl<const N: usize> Svf<N> {
    pub fn set(&mut self, cutoff_hz: f32, q: f32, rate: f32) {
        let fc = cutoff_hz.clamp(10.0, rate * 0.45);
        let g = (std::f32::consts::PI * fc / rate).tan();
        self.k = 1.0 / q.clamp(0.3, 8.0);
        self.a1 = 1.0 / (1.0 + g * (g + self.k));
        self.a2 = g * self.a1;
        self.a3 = g * self.a2;
    }

    #[inline]
    fn tick<const MODE: u8>(&mut self, input: [f32; N]) -> [f32; N] {
        std::array::from_fn(|i| {
            let v3 = input[i] - self.ic2[i];
            let v1 = self.a1 * self.ic1[i] + self.a2 * v3;
            let v2 = self.ic2[i] + self.a2 * self.ic1[i] + self.a3 * v3;
            self.ic1[i] = 2.0 * v1 - self.ic1[i] + DENORMAL;
            self.ic2[i] = 2.0 * v2 - self.ic2[i] + DENORMAL;
            match MODE {
                0 => v2,
                1 => input[i] - self.k * v1 - v2,
                _ => v1 * self.k,
            }
        })
    }

    #[inline]
    pub fn low(&mut self, input: [f32; N]) -> [f32; N] {
        self.tick::<0>(input)
    }

    #[inline]
    pub fn high(&mut self, input: [f32; N]) -> [f32; N] {
        self.tick::<1>(input)
    }

    #[inline]
    pub fn band(&mut self, input: [f32; N]) -> [f32; N] {
        self.tick::<2>(input)
    }

    pub fn clear(&mut self) {
        self.ic1 = [0.0; N];
        self.ic2 = [0.0; N];
    }
}

// Phase-coherent three-band Linkwitz–Riley 4th-order crossover.
#[derive(Default)]
pub struct Isolator {
    low_lp: [Svf<2>; 2],
    low_hp: [Svf<2>; 2],
    align_lp: [Svf<2>; 2],
    align_hp: [Svf<2>; 2],
    high_lp: [Svf<2>; 2],
    high_hp: [Svf<2>; 2],
}

impl Isolator {
    pub fn new(rate: f32) -> Self {
        let mut low = Svf::default();
        low.set(220.0, BUTTERWORTH_Q, rate);
        let mut high = Svf::default();
        high.set(2_600.0, BUTTERWORTH_Q, rate);
        Self {
            low_lp: [low; 2],
            low_hp: [low; 2],
            align_lp: [high; 2],
            align_hp: [high; 2],
            high_lp: [high; 2],
            high_hp: [high; 2],
        }
    }

    #[inline]
    pub fn process(&mut self, input: Stereo, bands: [f32; 3]) -> Stereo {
        let low = twice_low(&mut self.low_lp, input);
        let upper = twice_high(&mut self.low_hp, input);
        let align_lp = twice_low(&mut self.align_lp, low);
        let align_hp = twice_high(&mut self.align_hp, low);
        let mid = twice_low(&mut self.high_lp, upper);
        let high = twice_high(&mut self.high_hp, upper);
        std::array::from_fn(|i| {
            (align_lp[i] + align_hp[i]) * bands[0] + mid[i] * bands[1] + high[i] * bands[2]
        })
    }

    pub fn clear(&mut self) {
        for pair in [
            &mut self.low_lp,
            &mut self.low_hp,
            &mut self.align_lp,
            &mut self.align_hp,
            &mut self.high_lp,
            &mut self.high_hp,
        ] {
            for filter in pair {
                filter.clear();
            }
        }
    }
}

#[inline]
fn twice_low(pair: &mut [Svf<2>; 2], input: Stereo) -> Stereo {
    let sample = pair[0].low(input);
    pair[1].low(sample)
}

#[inline]
pub fn twice_high(pair: &mut [Svf<2>; 2], input: Stereo) -> Stereo {
    let sample = pair[0].high(input);
    pair[1].high(sample)
}

struct ReverbDelay {
    samples: Vec<f32>,
    cursor: usize,
    store: f32,
}

impl ReverbDelay {
    fn new(frames: usize) -> Self {
        Self { samples: vec![0.0; frames.max(16)], cursor: 0, store: 0.0 }
    }

    fn clear(&mut self) {
        self.samples.fill(0.0);
        self.cursor = 0;
        self.store = 0.0;
    }

    #[inline]
    fn push(&mut self, sample: f32) {
        self.samples[self.cursor] = sample;
        self.cursor = advance(self.cursor, self.samples.len());
    }

    #[inline]
    fn comb(&mut self, input: f32, damp: f32, feedback: f32) -> f32 {
        let output = self.samples[self.cursor];
        self.store = output * (1.0 - damp) + self.store * damp + DENORMAL;
        self.push(input + self.store * feedback);
        output
    }

    #[inline]
    fn allpass(&mut self, input: f32) -> f32 {
        let buffered = self.samples[self.cursor];
        self.push(input + buffered * 0.5 + DENORMAL);
        -input + buffered
    }
}

// Stereo hall reverb with a 250 Hz input high-pass and 22 ms pre-delay.
pub struct Reverb {
    combs: [[ReverbDelay; 8]; 2],
    allpass: [[ReverbDelay; 4]; 2],
    pre_delay: ReverbDelay,
    input_hpf: Svf<1>,
    feedback: f32,
    damp: f32,
    energy: f32,
}

impl Reverb {
    pub fn new(rate: f32) -> Self {
        let scale = rate / 44_100.0;
        let comb_tuning = [1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617];
        let allpass_tuning = [556, 441, 341, 225];
        let make_delay = |channel: usize, frames| {
            ReverbDelay::new(((frames + channel * 23) as f32 * scale) as usize)
        };
        let mut input_hpf = Svf::default();
        input_hpf.set(250.0, BUTTERWORTH_Q, rate);
        Self {
            combs: std::array::from_fn(|ch| std::array::from_fn(|i| make_delay(ch, comb_tuning[i]))),
            allpass: std::array::from_fn(|ch| std::array::from_fn(|i| make_delay(ch, allpass_tuning[i]))),
            pre_delay: ReverbDelay::new((rate * 0.022) as usize),
            input_hpf,
            feedback: 0.84,
            damp: 0.25,
            energy: 0.0,
        }
    }

    pub fn clear(&mut self) {
        self.combs.iter_mut().flatten().for_each(ReverbDelay::clear);
        self.allpass.iter_mut().flatten().for_each(ReverbDelay::clear);
        self.pre_delay.clear();
        self.input_hpf.clear();
        self.energy = 0.0;
    }

    pub fn configure(&mut self, size: f32, freeze: f32) {
        self.feedback = (0.7 + 0.28 * size.clamp(0.0, 1.0)) * (1.0 - freeze) + 0.995 * freeze;
        self.damp = 0.28 * (1.0 - freeze);
    }

    pub fn ringing(&self) -> bool {
        self.energy > 1e-6
    }

    pub fn process(&mut self, send: Stereo) -> Stereo {
        let clean = self.input_hpf.high([(send[0] + send[1]) * 0.015])[0];
        let input = self.pre_delay.samples[self.pre_delay.cursor];
        self.pre_delay.push(clean + DENORMAL);
        let output: Stereo = std::array::from_fn(|ch| {
            let mut sample = 0.0;
            for comb in &mut self.combs[ch] {
                sample += comb.comb(input, self.damp, self.feedback);
            }
            for allpass in &mut self.allpass[ch] {
                sample = allpass.allpass(sample);
            }
            sample * 2.6
        });
        self.energy = self.energy * 0.999 + (output[0].abs() + output[1].abs()) * 0.001;
        output
    }
}

#[inline]
pub fn advance(cursor: usize, len: usize) -> usize {
    if cursor + 1 == len { 0 } else { cursor + 1 }
}

