//! High-speed zero-dependency mixed-radix FFT and exact PyTorch/UVR-compatible STFT/iSTFT.
//!
//! Supports `n_fft = M * 2^k` for `M in {1, 3, 5, 15}` (covering MDX-Net sizes 4096, 5120,
//! 6144, 7680, 8192) and packs stereo L/R into a single complex FFT for 2x throughput.

use std::f32::consts::PI;

#[derive(Clone, Copy, Default, Debug)]
pub struct Complex {
    pub re: f32,
    pub im: f32,
}

impl Complex {
    #[inline(always)]
    pub const fn new(re: f32, im: f32) -> Self {
        Self { re, im }
    }

    #[inline(always)]
    pub fn add(self, o: Self) -> Self {
        Self::new(self.re + o.re, self.im + o.im)
    }

    #[inline(always)]
    pub fn sub(self, o: Self) -> Self {
        Self::new(self.re - o.re, self.im - o.im)
    }

    #[inline(always)]
    pub fn mul(self, o: Self) -> Self {
        Self::new(
            self.re * o.re - self.im * o.im,
            self.re * o.im + self.im * o.re,
        )
    }
}

struct Radix2Plan {
    n: usize,
    bitrev: Vec<usize>,
    twiddles_fwd: Vec<Complex>,
    twiddles_inv: Vec<Complex>,
}

impl Radix2Plan {
    fn new(n: usize) -> Self {
        assert!(n.is_power_of_two() && n >= 2);
        let bits = n.trailing_zeros();
        let bitrev: Vec<usize> = (0..n)
            .map(|i| i.reverse_bits() >> (usize::BITS - bits))
            .collect();
        let mut twiddles_fwd = Vec::with_capacity(n);
        let mut twiddles_inv = Vec::with_capacity(n);
        let mut len = 2;
        while len <= n {
            let half = len / 2;
            let step = -2.0 * std::f64::consts::PI / (len as f64);
            for j in 0..half {
                let ang = step * (j as f64);
                let c = ang.cos() as f32;
                let s = ang.sin() as f32;
                twiddles_fwd.push(Complex::new(c, s));
                twiddles_inv.push(Complex::new(c, -s));
            }
            len <<= 1;
        }
        Self {
            n,
            bitrev,
            twiddles_fwd,
            twiddles_inv,
        }
    }

    fn execute(&self, buf: &mut [Complex], inverse: bool) {
        let n = self.n;
        for i in 0..n {
            let j = self.bitrev[i];
            if i < j {
                buf.swap(i, j);
            }
        }
        let twiddles = if inverse {
            &self.twiddles_inv
        } else {
            &self.twiddles_fwd
        };
        let mut tw_offset = 0;
        let mut len = 2;
        while len <= n {
            let half = len >> 1;
            let mut start = 0;
            while start < n {
                for j in 0..half {
                    let w = twiddles[tw_offset + j];
                    let u = buf[start + j];
                    let v = buf[start + j + half].mul(w);
                    buf[start + j] = u.add(v);
                    buf[start + j + half] = u.sub(v);
                }
                start += len;
            }
            tw_offset += half;
            len <<= 1;
        }
    }
}

pub struct MixedFft {
    n: usize,
    m: usize,
    p: usize,
    r2: Radix2Plan,
    /// Twiddles `W_N^{r * p_idx}` for r in 1..m, p_idx in 0..p.
    outer_fwd: Vec<Complex>,
    outer_inv: Vec<Complex>,
    /// Small `m x m` DFT matrix for combining `m` sub-FFTs.
    small_fwd: Vec<Complex>,
    small_inv: Vec<Complex>,
}

impl MixedFft {
    pub fn new(n: usize) -> Option<Self> {
        if n < 4 || n % 2 != 0 {
            return None;
        }
        let mut p = n;
        let mut m = 1usize;
        while p % 3 == 0 {
            p /= 3;
            m *= 3;
        }
        while p % 5 == 0 {
            p /= 5;
            m *= 5;
        }
        if !p.is_power_of_two() || p < 2 || m > 15 {
            return None;
        }
        let r2 = Radix2Plan::new(p);
        let mut outer_fwd = vec![Complex::default(); m * p];
        let mut outer_inv = vec![Complex::default(); m * p];
        for r in 0..m {
            for k in 0..p {
                let ang = -2.0 * std::f64::consts::PI * ((r * k) as f64) / (n as f64);
                let c = ang.cos() as f32;
                let s = ang.sin() as f32;
                outer_fwd[r * p + k] = Complex::new(c, s);
                outer_inv[r * p + k] = Complex::new(c, -s);
            }
        }
        let mut small_fwd = vec![Complex::default(); m * m];
        let mut small_inv = vec![Complex::default(); m * m];
        for s in 0..m {
            for r in 0..m {
                let ang = -2.0 * std::f64::consts::PI * ((r * s) as f64) / (m as f64);
                let c = ang.cos() as f32;
                let s_val = ang.sin() as f32;
                small_fwd[s * m + r] = Complex::new(c, s_val);
                small_inv[s * m + r] = Complex::new(c, -s_val);
            }
        }
        Some(Self {
            n,
            m,
            p,
            r2,
            outer_fwd,
            outer_inv,
            small_fwd,
            small_inv,
        })
    }

    /// Executes out-of-place FFT (`input` -> `output`, both length `n`) using `scratch` (length `n`).
    pub fn execute(&self, input: &[Complex], output: &mut [Complex], scratch: &mut [Complex], inverse: bool) {
        if self.m == 1 {
            output[..self.n].copy_from_slice(&input[..self.n]);
            self.r2.execute(&mut output[..self.n], inverse);
            return;
        }
        let m = self.m;
        let p = self.p;
        // Step 1: Run `m` radix-2 sub-FFTs of length `p`.
        for r in 0..m {
            let sub = &mut scratch[r * p..(r + 1) * p];
            for q in 0..p {
                sub[q] = input[q * m + r];
            }
            self.r2.execute(sub, inverse);
        }
        // Step 2: Apply outer twiddles and combine `m` sub-results for each frequency bin `k`.
        let outer = if inverse { &self.outer_inv } else { &self.outer_fwd };
        let small = if inverse { &self.small_inv } else { &self.small_fwd };
        if m == 15 {
            // Factorized 3 x 5 Cooley-Tukey combine for m = 15 (34 complex ops vs 225 in 15x15 DFT).
            const COS120: f32 = -0.5;
            const SIN120_FWD: f32 = -0.8660254;
            const C72: f32 = 0.3090170;
            const C144: f32 = -0.8090170;
            const S72_FWD: f32 = -0.9510565;
            const S144_FWD: f32 = -0.58778525;
            let sign = if inverse { -1.0f32 } else { 1.0f32 };
            let sin120 = SIN120_FWD * sign;
            let s72 = S72_FWD * sign;
            let s144 = S144_FWD * sign;
            // W_15^{u * b} for u in 0..3, b in 0..5 (only u=1,2, b=1..4 need twiddles)
            let mut w15 = [Complex::default(); 15];
            for u in 0..3usize {
                for b in 0..5usize {
                    let ang = -2.0 * std::f64::consts::PI * ((u * b) as f64) / 15.0;
                    w15[u * 5 + b] = Complex::new(ang.cos() as f32, (ang.sin() as f32) * sign);
                }
            }
            for k in 0..p {
                let mut x = [Complex::default(); 15];
                x[0] = scratch[k];
                for r in 1..15 {
                    x[r] = scratch[r * p + k].mul(outer[r * p + k]);
                }
                // 5 independent 3-point DFTs on indices (b, b+5, b+10) with W_15^{u*b} twiddle
                let mut t = [Complex::default(); 15];
                for b in 0..5 {
                    let x0 = x[b];
                    let x1 = x[b + 5];
                    let x2 = x[b + 10];
                    let sum12 = x1.add(x2);
                    let dif12 = x1.sub(x2);
                    let re_p = x0.re + sum12.re * COS120;
                    let im_p = x0.im + sum12.im * COS120;
                    let rot_re = -dif12.im * sin120;
                    let rot_im = dif12.re * sin120;
                    t[b] = x0.add(sum12);
                    let y1 = Complex::new(re_p + rot_re, im_p + rot_im);
                    let y2 = Complex::new(re_p - rot_re, im_p - rot_im);
                    t[5 + b] = y1.mul(w15[5 + b]);
                    t[10 + b] = y2.mul(w15[10 + b]);
                }
                // 3 independent 5-point DFTs outputting s = u + 3*v
                for u in 0..3 {
                    let row = &t[u * 5..(u + 1) * 5];
                    let t0 = row[0];
                    let s14 = row[1].add(row[4]);
                    let d14 = row[1].sub(row[4]);
                    let s23 = row[2].add(row[3]);
                    let d23 = row[2].sub(row[3]);

                    output[u * p + k] = t0.add(s14).add(s23);

                    let a1_re = t0.re + C72 * s14.re + C144 * s23.re;
                    let a1_im = t0.im + C72 * s14.im + C144 * s23.im;
                    let b1_re = -(d14.im * s72 + d23.im * s144);
                    let b1_im = d14.re * s72 + d23.re * s144;
                    output[(u + 3) * p + k] = Complex::new(a1_re + b1_re, a1_im + b1_im);
                    output[(u + 12) * p + k] = Complex::new(a1_re - b1_re, a1_im - b1_im);

                    let a2_re = t0.re + C144 * s14.re + C72 * s23.re;
                    let a2_im = t0.im + C144 * s14.im + C72 * s23.im;
                    let b2_re = -(d14.im * s144 - d23.im * s72);
                    let b2_im = d14.re * s144 - d23.re * s72;
                    output[(u + 6) * p + k] = Complex::new(a2_re + b2_re, a2_im + b2_im);
                    output[(u + 9) * p + k] = Complex::new(a2_re - b2_re, a2_im - b2_im);
                }
            }
            return;
        }
        let mut col = [Complex::default(); 16];
        for k in 0..p {
            col[0] = scratch[k];
            for r in 1..m {
                col[r] = scratch[r * p + k].mul(outer[r * p + k]);
            }
            for s in 0..m {
                let row = &small[s * m..(s + 1) * m];
                let mut acc = col[0];
                for r in 1..m {
                    acc = acc.add(col[r].mul(row[r]));
                }
                output[s * p + k] = acc;
            }
        }
    }
}

/// Precomputed stereo STFT / iSTFT engine matching PyTorch/UVR `torch.stft(..., center=True, periodic=True)`.
pub struct MdxStft {
    pub n_fft: usize,
    pub hop: usize,
    pub dim_f: usize,
    pub dim_t: usize,
    pub chunk_size: usize,
    fft: MixedFft,
    window: Vec<f32>,
    inv_window_sum: Vec<f32>,
    fft_in: Vec<Complex>,
    fft_out: Vec<Complex>,
    fft_scratch: Vec<Complex>,
    ola_l: Vec<f32>,
    ola_r: Vec<f32>,
}

impl MdxStft {
    pub fn new(n_fft: usize, hop: usize, dim_f: usize, dim_t: usize) -> Option<Self> {
        let n_bins = n_fft / 2 + 1;
        if hop == 0 || dim_t < 2 || dim_f == 0 || dim_f > n_bins {
            return None;
        }
        let fft = MixedFft::new(n_fft)?;
        let chunk_size = hop * (dim_t - 1);
        let pad = n_fft / 2;
        let padded_len = chunk_size + n_fft;

        // Periodic Hann window matching `torch.hann_window(n_fft, periodic=True)`
        let window: Vec<f32> = (0..n_fft)
            .map(|n| 0.5 * (1.0 - (2.0 * PI * (n as f32) / (n_fft as f32)).cos()))
            .collect();

        // Precompute inverse squared-window normalization for `center=True` iSTFT
        let mut wsum = vec![0.0f32; padded_len];
        for t in 0..dim_t {
            let base = t * hop;
            for n in 0..n_fft {
                let w = window[n];
                wsum[base + n] += w * w;
            }
        }
        let inv_window_sum: Vec<f32> = (0..chunk_size)
            .map(|i| {
                let s = wsum[pad + i];
                if s > 1e-11 { 1.0 / s } else { 0.0 }
            })
            .collect();

        Some(Self {
            n_fft,
            hop,
            dim_f,
            dim_t,
            chunk_size,
            fft,
            window,
            inv_window_sum,
            fft_in: vec![Complex::default(); n_fft],
            fft_out: vec![Complex::default(); n_fft],
            fft_scratch: vec![Complex::default(); n_fft],
            ola_l: vec![0.0; padded_len],
            ola_r: vec![0.0; padded_len],
        })
    }

    #[inline(always)]
    fn reflect_sample(slice: &[f32], idx: isize) -> f32 {
        let len = slice.len() as isize;
        if len <= 1 {
            return slice.first().copied().unwrap_or(0.0);
        }
        let mut i = idx;
        while i < 0 || i >= len {
            if i < 0 {
                i = -i;
            }
            if i >= len {
                i = 2 * (len - 1) - i;
            }
        }
        slice[i as usize]
    }

    /// Number of high-frequency bins above `dim_f` up to Nyquist (`n_fft / 2 + 1`).
    pub fn air_bins(&self) -> usize {
        (self.n_fft / 2 + 1).saturating_sub(self.dim_f)
    }

    /// Computes forward stereo STFT into NCHW tensor `[1, 4, dim_f, dim_t]`
    /// with channels `[L_re, L_im, R_re, R_im]`.
    #[cfg(test)]
    pub fn forward(&mut self, left: &[f32], right: &[f32], spec_out: &mut [f32]) {
        self.forward_with_air(left, right, spec_out, None);
    }

    /// Computes forward stereo STFT into `spec_out` (`0..dim_f`) and optionally captures
    /// ultra-high air bins (`dim_f..=n_fft/2`) into `air_out` (`[4, air_bins, dim_t]`) at 0 extra FFT cost.
    pub fn forward_with_air(
        &mut self,
        left: &[f32],
        right: &[f32],
        spec_out: &mut [f32],
        mut air_out: Option<&mut [f32]>,
    ) {
        let n_fft = self.n_fft;
        let half = n_fft / 2;
        let hop = self.hop;
        let dim_f = self.dim_f;
        let dim_t = self.dim_t;
        let pad = (n_fft / 2) as isize;
        let plane = dim_f * dim_t;
        let air_bins = self.air_bins();
        let air_plane = air_bins * dim_t;
        debug_assert!(left.len() >= self.chunk_size && right.len() >= self.chunk_size);
        debug_assert!(spec_out.len() >= 4 * plane);

        let left_c = &left[..self.chunk_size];
        let right_c = &right[..self.chunk_size];

        for t in 0..dim_t {
            let start = (t * hop) as isize - pad;
            if start >= 0 && (start as usize) + n_fft <= self.chunk_size {
                let s = start as usize;
                for n in 0..n_fft {
                    let w = self.window[n];
                    self.fft_in[n] = Complex::new(left_c[s + n] * w, right_c[s + n] * w);
                }
            } else {
                for n in 0..n_fft {
                    let w = self.window[n];
                    let pos = start + n as isize;
                    let l = Self::reflect_sample(left_c, pos);
                    let r = Self::reflect_sample(right_c, pos);
                    self.fft_in[n] = Complex::new(l * w, r * w);
                }
            }

            self.fft
                .execute(&self.fft_in, &mut self.fft_out, &mut self.fft_scratch, false);

            // Unpack stereo L/R spectra from packed complex FFT output.
            for f in 0..dim_f {
                let z = self.fft_out[f];
                let z_mir = if f == 0 {
                    self.fft_out[0]
                } else {
                    self.fft_out[n_fft - f]
                };
                let l_re = 0.5 * (z.re + z_mir.re);
                let l_im = 0.5 * (z.im - z_mir.im);
                let r_re = 0.5 * (z.im + z_mir.im);
                let r_im = 0.5 * (z_mir.re - z.re);

                let idx = f * dim_t + t;
                spec_out[idx] = l_re;
                spec_out[plane + idx] = l_im;
                spec_out[2 * plane + idx] = r_re;
                spec_out[3 * plane + idx] = r_im;
            }

            if let Some(air) = air_out.as_deref_mut() {
                if air_bins > 0 && air.len() >= 4 * air_plane {
                    for a in 0..air_bins {
                        let f = dim_f + a;
                        let z = self.fft_out[f];
                        let z_mir = if f == half {
                            self.fft_out[half]
                        } else {
                            self.fft_out[n_fft - f]
                        };
                        let l_re = 0.5 * (z.re + z_mir.re);
                        let l_im = 0.5 * (z.im - z_mir.im);
                        let r_re = 0.5 * (z.im + z_mir.im);
                        let r_im = 0.5 * (z_mir.re - z.re);

                        let idx = a * dim_t + t;
                        air[idx] = l_re;
                        air[air_plane + idx] = l_im;
                        air[2 * air_plane + idx] = r_re;
                        air[3 * air_plane + idx] = r_im;
                    }
                }
            }
        }
    }

    /// Computes inverse stereo STFT from NCHW tensor `[1, 4, dim_f, dim_t]` into `out_l`, `out_r`.
    pub fn inverse(&mut self, spec_in: &[f32], out_l: &mut [f32], out_r: &mut [f32]) {
        self.inverse_with_air(spec_in, None, out_l, out_r);
    }

    /// Computes inverse stereo STFT from `spec_in` (`0..dim_f`) plus optional ultra-high
    /// `air_in` (`dim_f..=n_fft/2`) for seamless >17.6 kHz studio cymbal/air restoration.
    pub fn inverse_with_air(
        &mut self,
        spec_in: &[f32],
        air_in: Option<&[f32]>,
        out_l: &mut [f32],
        out_r: &mut [f32],
    ) {
        let n_fft = self.n_fft;
        let half = n_fft / 2;
        let hop = self.hop;
        let dim_f = self.dim_f;
        let dim_t = self.dim_t;
        let plane = dim_f * dim_t;
        let air_bins = self.air_bins();
        let air_plane = air_bins * dim_t;
        let inv_n = 1.0 / (n_fft as f32);
        debug_assert!(spec_in.len() >= 4 * plane);
        debug_assert!(out_l.len() >= self.chunk_size && out_r.len() >= self.chunk_size);

        self.ola_l.fill(0.0);
        self.ola_r.fill(0.0);

        let air_slice = air_in.filter(|a| air_bins > 0 && a.len() >= 4 * air_plane);

        for t in 0..dim_t {
            self.fft_in.fill(Complex::default());
            // Bin 0 (DC, purely real for real signals)
            {
                let l_re = spec_in[t];
                let r_re = spec_in[2 * plane + t];
                self.fft_in[0] = Complex::new(l_re, r_re);
            }
            // Bins 1 .. min(dim_f, half)
            let upper = dim_f.min(half);
            for f in 1..upper {
                let idx = f * dim_t + t;
                let l_re = spec_in[idx];
                let l_im = spec_in[plane + idx];
                let r_re = spec_in[2 * plane + idx];
                let r_im = spec_in[3 * plane + idx];
                // Z[k] = L[k] + i R[k]
                self.fft_in[f] = Complex::new(l_re - r_im, l_im + r_re);
                // Z[N-k] = conj(L[k]) + i conj(R[k])
                self.fft_in[n_fft - f] = Complex::new(l_re + r_im, -l_im + r_re);
            }
            // Optional ultra-high air bins: dim_f .. half (and Nyquist at half)
            if let Some(air) = air_slice {
                for a in 0..air_bins {
                    let f = dim_f + a;
                    let idx = a * dim_t + t;
                    if f < half {
                        let l_re = air[idx];
                        let l_im = air[air_plane + idx];
                        let r_re = air[2 * air_plane + idx];
                        let r_im = air[3 * air_plane + idx];
                        self.fft_in[f] = Complex::new(l_re - r_im, l_im + r_re);
                        self.fft_in[n_fft - f] = Complex::new(l_re + r_im, -l_im + r_re);
                    } else if f == half {
                        let l_re = air[idx];
                        let r_re = air[2 * air_plane + idx];
                        self.fft_in[half] = Complex::new(l_re, r_re);
                    }
                }
            } else if dim_f > half {
                // Nyquist bin when dim_f includes n_fft/2 directly
                let idx = half * dim_t + t;
                let l_re = spec_in[idx];
                let r_re = spec_in[2 * plane + idx];
                self.fft_in[half] = Complex::new(l_re, r_re);
            }

            self.fft
                .execute(&self.fft_in, &mut self.fft_out, &mut self.fft_scratch, true);

            let base = t * hop;
            for n in 0..n_fft {
                let w = self.window[n] * inv_n;
                let v = self.fft_out[n];
                self.ola_l[base + n] += v.re * w;
                self.ola_r[base + n] += v.im * w;
            }
        }

        for i in 0..self.chunk_size {
            let scale = self.inv_window_sum[i];
            out_l[i] = self.ola_l[half + i] * scale;
            out_r[i] = self.ola_r[half + i] * scale;
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn mixed_fft_matches_naive_dft() {
        for &n in &[48usize, 80, 120] {
            let plan = MixedFft::new(n).expect("plan");
            let input: Vec<Complex> = (0..n)
                .map(|i| Complex::new(((i as f32) * 0.37).sin(), ((i as f32) * 0.71).cos()))
                .collect();
            let mut out = vec![Complex::default(); n];
            let mut scratch = vec![Complex::default(); n];
            plan.execute(&input, &mut out, &mut scratch, false);

            let mut max_err = 0.0f32;
            for k in 0..n {
                let mut re = 0.0f64;
                let mut im = 0.0f64;
                for j in 0..n {
                    let ang = -2.0 * std::f64::consts::PI * ((j * k) as f64) / (n as f64);
                    let c = ang.cos();
                    let s = ang.sin();
                    re += input[j].re as f64 * c - input[j].im as f64 * s;
                    im += input[j].re as f64 * s + input[j].im as f64 * c;
                }
                let err = ((out[k].re - re as f32).powi(2) + (out[k].im - im as f32).powi(2)).sqrt();
                if err > max_err {
                    max_err = err;
                }
            }
            assert!(max_err < 1e-3, "n={n} max_err={max_err}");

            // Inverse check
            let mut back = vec![Complex::default(); n];
            plan.execute(&out, &mut back, &mut scratch, true);
            let mut inv_err = 0.0f32;
            for j in 0..n {
                let e_re = (back[j].re / n as f32 - input[j].re).abs();
                let e_im = (back[j].im / n as f32 - input[j].im).abs();
                inv_err = inv_err.max(e_re).max(e_im);
            }
            assert!(inv_err < 1e-5, "n={n} inv_err={inv_err}");
        }
    }

    #[test]
    fn stft_istft_roundtrip_exact_5120_6144_and_7680() {
        for &(n_fft, dim_f) in &[(5120usize, 2561usize), (6144usize, 3073usize), (7680usize, 3841usize)] {
            let dim_t = 32;
            let hop = 1024;
            let mut stft = MdxStft::new(n_fft, hop, dim_f, dim_t).expect("stft");
            let len = stft.chunk_size;
            let mut l = vec![0.0f32; len];
            let mut r = vec![0.0f32; len];
            for i in 0..len {
                let t = i as f32 / 44100.0;
                l[i] = 0.5 * (2.0 * PI * 440.0 * t).sin() + 0.3 * (2.0 * PI * 3200.0 * t).cos();
                r[i] = 0.4 * (2.0 * PI * 880.0 * t).cos() - 0.25 * (2.0 * PI * 110.0 * t).sin();
            }
            let mut spec = vec![0.0f32; 4 * dim_f * dim_t];
            stft.forward(&l, &r, &mut spec);
            let mut out_l = vec![0.0f32; len];
            let mut out_r = vec![0.0f32; len];
            stft.inverse(&spec, &mut out_l, &mut out_r);

            let mut max_err = 0.0f32;
            for i in 0..len {
                max_err = max_err
                    .max((out_l[i] - l[i]).abs())
                    .max((out_r[i] - r[i]).abs());
            }
            assert!(max_err < 1e-4, "n_fft={n_fft} roundtrip max_err={max_err}");
        }
    }

    #[test]
    fn stft_air_restoration_preserves_19khz_above_dim_f() {
        let n_fft = 7680usize;
        let dim_f = 3072usize; // 17,640 Hz cutoff (Kim_Inst)
        let dim_t = 32usize;
        let hop = 1024usize;
        let mut stft = MdxStft::new(n_fft, hop, dim_f, dim_t).expect("stft");
        let len = stft.chunk_size;
        let mut l = vec![0.0f32; len];
        let mut r = vec![0.0f32; len];
        for i in 0..len {
            let t = i as f32 / 44_100.0;
            l[i] = 0.4 * (2.0 * PI * 440.0 * t).sin() + 0.35 * (2.0 * PI * 19_500.0 * t).sin();
            r[i] = 0.3 * (2.0 * PI * 880.0 * t).cos() + 0.25 * (2.0 * PI * 20_200.0 * t).cos();
        }
        let mut spec = vec![0.0f32; 4 * dim_f * dim_t];
        let mut air = vec![0.0f32; 4 * stft.air_bins() * dim_t];
        stft.forward_with_air(&l, &r, &mut spec, Some(&mut air));
        let mut out_l = vec![0.0f32; len];
        let mut out_r = vec![0.0f32; len];
        stft.inverse_with_air(&spec, Some(&air), &mut out_l, &mut out_r);
        let mut max_err = 0.0f32;
        for i in 0..len {
            max_err = max_err
                .max((out_l[i] - l[i]).abs())
                .max((out_r[i] - r[i]).abs());
        }
        assert!(max_err < 1e-4, "air restoration roundtrip max_err={max_err}");
    }
}
