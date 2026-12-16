//! Non-causal MDX-Net inference engine backed by MNN 3.6.2 (ARMv8.2 native FP16 + Winograd)
//! with zero-copy NCHW tensor buffers, 4-layer anti-whine spectral conditioning (zero-input
//! bias calibration, per-bin complex Wiener energy bound, soft silence-floor gate, and optional
//! UVR5 phase-inversion denoising), sub-bass & ultra-high air preservation, dynamic dim_t
//! fast-start (128 -> 256), and real-time windowed-sinc aligned PCM mixing.

use crate::mdx_fft::MdxStft;
use crate::vocal_dsp::{find_alignment_lag, soft_limit, SincTable};
use std::ffi::{c_char, c_int, c_void};
use std::ptr::NonNull;

type Ptr = *mut c_void;

extern "C" {
    fn mnn_open(path: *const c_char, threads: c_int, dim_f: c_int, dim_t: c_int) -> Ptr;
    fn mnn_resize_t(ctx: Ptr, new_dim_t: c_int) -> c_int;
    fn mnn_input_ptr(ctx: Ptr) -> *mut f32;
    fn mnn_output_ptr(ctx: Ptr) -> *mut f32;
    fn mnn_run(ctx: Ptr) -> c_int;
    fn mnn_close(ctx: Ptr);
}

struct MnnCtx(NonNull<c_void>);

impl Drop for MnnCtx {
    fn drop(&mut self) {
        unsafe { mnn_close(self.0.as_ptr()) }
    }
}

pub struct MdxSession {
    ctx: MnnCtx,
    input_ptr: NonNull<f32>,
    output_ptr: NonNull<f32>,
    elements: usize,
    mix_backup: Vec<f32>,
    air_backup: Vec<f32>,
    pos_output: Vec<f32>,
    bias_2d: Vec<f32>,
    bias_2d_dim_t: usize,
    bias_1d: Vec<f32>,
    mix_l: Vec<f32>,
    mix_r: Vec<f32>,
    out_l: Vec<f32>,
    out_r: Vec<f32>,
    stft: MdxStft,
    compensate: f32,
    outputs_vocals: bool,
    sub_lo_bin: usize,
    sub_hi_bin: usize,
    vocal_hi_lo_bin: usize,
    vocal_hi_hi_bin: usize,
}

impl MdxSession {
    pub unsafe fn create(
        path: *const c_char,
        threads: i32,
        n_fft: usize,
        hop: usize,
        dim_f: usize,
        dim_t: usize,
        compensate: f32,
        outputs_vocals: bool,
    ) -> Option<Self> {
        if path.is_null() || !compensate.is_finite() || compensate <= 0.1 || compensate > 4.0 {
            return None;
        }
        let stft = MdxStft::new(n_fft, hop, dim_f, dim_t)?;
        let raw = mnn_open(path, threads, dim_f as c_int, dim_t as c_int);
        let ctx = MnnCtx(NonNull::new(raw)?);
        let input_ptr = NonNull::new(mnn_input_ptr(ctx.0.as_ptr()))?;
        let output_ptr = NonNull::new(mnn_output_ptr(ctx.0.as_ptr()))?;

        // Sub-bass frequency transition: < 68 Hz 100% protected, cosine blend 68..96 Hz.
        let hz_per_bin = 44_100.0 / (n_fft as f32);
        let sub_lo_bin = ((68.0 / hz_per_bin).floor() as usize).clamp(3, dim_f.saturating_sub(2));
        let sub_hi_bin = ((96.0 / hz_per_bin).ceil() as usize).clamp(sub_lo_bin + 1, dim_f);

        // Vocal high-frequency protection (for vocal-subtraction models like 9703):
        // smoothly taper predicted vocal subtraction to 0 across 12.2..13.5 kHz so cymbals stay
        // untouched and the 13.63 kHz edge carrier tone cannot leak into the instrumental.
        let vocal_hi_lo_bin = ((12_200.0 / hz_per_bin).floor() as usize)
            .clamp(sub_hi_bin + 1, dim_f.saturating_sub(8));
        let vocal_hi_hi_bin = ((13_500.0 / hz_per_bin).ceil() as usize)
            .clamp(vocal_hi_lo_bin + 1, dim_f);

        let chunk_size = stft.chunk_size;
        let elements = 4 * dim_f * dim_t;
        let air_elems = if !outputs_vocals {
            4 * stft.air_bins() * dim_t
        } else {
            0
        };

        Some(Self {
            ctx,
            input_ptr,
            output_ptr,
            elements,
            mix_backup: vec![0.0f32; elements],
            air_backup: vec![0.0f32; air_elems],
            pos_output: Vec::new(),
            bias_2d: Vec::new(),
            bias_2d_dim_t: 0,
            bias_1d: Vec::new(),
            mix_l: vec![0.0f32; chunk_size],
            mix_r: vec![0.0f32; chunk_size],
            out_l: vec![0.0f32; chunk_size],
            out_r: vec![0.0f32; chunk_size],
            stft,
            compensate,
            outputs_vocals,
            sub_lo_bin,
            sub_hi_bin,
            vocal_hi_lo_bin,
            vocal_hi_hi_bin,
        })
    }

    pub fn chunk_size(&self) -> usize {
        self.stft.chunk_size
    }

    pub fn xnnpack_active(&self) -> bool {
        true
    }

    /// Dynamically resizes time dimension `dim_t` (e.g., 128 for fast-start/seek <-> 256 for
    /// full-context lookahead) while keeping the loaded weights and calibrated bias warm in RAM.
    pub fn set_dim_t(&mut self, new_dim_t: usize) -> bool {
        if new_dim_t == self.stft.dim_t {
            return true;
        }
        if !(32..=512).contains(&new_dim_t) || new_dim_t % 16 != 0 {
            return false;
        }
        let ok = unsafe { mnn_resize_t(self.ctx.0.as_ptr(), new_dim_t as c_int) != 0 };
        if !ok {
            return false;
        }
        let Some(in_ptr) = NonNull::new(unsafe { mnn_input_ptr(self.ctx.0.as_ptr()) }) else {
            return false;
        };
        let Some(out_ptr) = NonNull::new(unsafe { mnn_output_ptr(self.ctx.0.as_ptr()) }) else {
            return false;
        };
        let Some(new_stft) = MdxStft::new(self.stft.n_fft, self.stft.hop, self.stft.dim_f, new_dim_t) else {
            return false;
        };
        self.input_ptr = in_ptr;
        self.output_ptr = out_ptr;
        self.stft = new_stft;
        self.elements = 4 * self.stft.dim_f * new_dim_t;
        self.mix_backup.resize(self.elements, 0.0);
        if !self.outputs_vocals {
            self.air_backup.resize(4 * self.stft.air_bins() * new_dim_t, 0.0);
        }
        let chunk_size = self.stft.chunk_size;
        self.mix_l.resize(chunk_size, 0.0);
        self.mix_r.resize(chunk_size, 0.0);
        self.out_l.resize(chunk_size, 0.0);
        self.out_r.resize(chunk_size, 0.0);
        true
    }

    /// Runs a zero-input pass `M(0)` (or loads cached `M(0)` from `bias_path`) to capture the
    /// model's internal Conv/InstanceNorm carrier bias (e.g. 15,004 Hz in Kim_Inst, 13,630 Hz in
    /// 9703) so subsequent chunks subtract it at zero extra inference cost.
    pub fn load_or_calibrate_bias(&mut self, bias_path: Option<&str>, allow_run: bool) -> bool {
        let dim_f = self.stft.dim_f;
        let dim_t = self.stft.dim_t;
        if self.bias_2d_dim_t == dim_t && self.bias_2d.len() == self.elements {
            return true;
        }
        // Try instant load from persistent bias cache (<3 ms) so M(0) never blocks playback!
        if let Some(p) = bias_path {
            if self.try_load_bias_file(p, dim_f, dim_t) {
                return true;
            }
        }
        if !allow_run {
            return false;
        }
        let input_spec = unsafe { std::slice::from_raw_parts_mut(self.input_ptr.as_ptr(), self.elements) };
        input_spec.fill(0.0);
        let ok = unsafe { mnn_run(self.ctx.0.as_ptr()) != 0 };
        if !ok {
            return false;
        }
        let output_spec = unsafe { std::slice::from_raw_parts(self.output_ptr.as_ptr(), self.elements) };
        self.bias_2d.resize(self.elements, 0.0);
        for (dst, &src) in self.bias_2d.iter_mut().zip(output_spec.iter()) {
            *dst = if src.is_finite() { src } else { 0.0 };
        }
        self.bias_2d_dim_t = dim_t;
        self.rebuild_bias_1d();
        if let Some(p) = bias_path {
            self.save_bias_file(p, dim_f, dim_t);
        }
        true
    }

    pub fn try_load_bias_file(&mut self, path: &str, dim_f: usize, dim_t: usize) -> bool {
        let Ok(bytes) = std::fs::read(path) else {
            return false;
        };
        let expected_bytes = 12 + self.elements * 4;
        if bytes.len() != expected_bytes || &bytes[0..4] != b"SVB1" {
            return false;
        }
        let file_df = u32::from_le_bytes(bytes[4..8].try_into().unwrap()) as usize;
        let file_dt = u32::from_le_bytes(bytes[8..12].try_into().unwrap()) as usize;
        if file_df != dim_f || file_dt != dim_t {
            return false;
        }
        self.bias_2d.resize(self.elements, 0.0);
        for (i, chunk) in bytes[12..].chunks_exact(4).enumerate() {
            let v = f32::from_le_bytes(chunk.try_into().unwrap());
            self.bias_2d[i] = if v.is_finite() { v } else { 0.0 };
        }
        self.bias_2d_dim_t = dim_t;
        self.rebuild_bias_1d();
        true
    }

    fn save_bias_file(&self, path: &str, dim_f: usize, dim_t: usize) {
        if self.bias_2d.len() != self.elements {
            return;
        }
        let tmp = format!("{path}.tmp");
        let mut out = Vec::with_capacity(12 + self.elements * 4);
        out.extend_from_slice(b"SVB1");
        out.extend_from_slice(&(dim_f as u32).to_le_bytes());
        out.extend_from_slice(&(dim_t as u32).to_le_bytes());
        for &v in &self.bias_2d {
            out.extend_from_slice(&v.to_le_bytes());
        }
        if std::fs::write(&tmp, &out).is_ok() {
            let _ = std::fs::rename(&tmp, path);
        } else {
            let _ = std::fs::remove_file(&tmp);
        }
    }

    fn rebuild_bias_1d(&mut self) {
        let dim_f = self.stft.dim_f;
        let dim_t = self.stft.dim_t;
        self.bias_1d.resize(4 * dim_f, 0.0);
        let plane = dim_f * dim_t;
        let inv_t = 1.0 / (dim_t as f32);
        for c in 0..4 {
            let c_base = c * plane;
            for f in 0..dim_f {
                let row = &self.bias_2d[c_base + f * dim_t..c_base + (f + 1) * dim_t];
                let sum: f32 = row.iter().copied().sum();
                self.bias_1d[c * dim_f + f] = sum * inv_t;
            }
        }
    }

    /// Separates one interleaved stereo 44.1 kHz `i16` chunk of `chunk_size` frames into an
    /// interleaved stereo 44.1 kHz `i16` instrumental chunk of `chunk_size` frames.
    pub fn process_chunk_i16(
        &mut self,
        mix_stereo: &[i16],
        out_inst_stereo: &mut [i16],
        deep_clean: bool,
        preserve_bass_air: bool,
    ) -> bool {
        let n = self.stft.chunk_size;
        if mix_stereo.len() < n * 2 || out_inst_stereo.len() < n * 2 {
            return false;
        }
        const INV16: f32 = 1.0 / 32768.0;
        for i in 0..n {
            self.mix_l[i] = (mix_stereo[i * 2] as f32) * INV16;
            self.mix_r[i] = (mix_stereo[i * 2 + 1] as f32) * INV16;
        }

        let dim_f = self.stft.dim_f;
        let dim_t = self.stft.dim_t;
        let plane = dim_f * dim_t;
        let capture_air = !self.outputs_vocals && preserve_bass_air && !self.air_backup.is_empty();

        {
            let input_spec = unsafe { std::slice::from_raw_parts_mut(self.input_ptr.as_ptr(), self.elements) };
            // 1. Forward STFT directly into MNN's NCHW host input buffer -> [1, 4, dim_f, dim_t]
            //    and optionally capture >dim_f ultra-high air bins in the same FFT pass.
            let air_opt = if capture_air {
                Some(self.air_backup.as_mut_slice())
            } else {
                None
            };
            self.stft.forward_with_air(&self.mix_l, &self.mix_r, input_spec, air_opt);

            // Save complete pristine input spectrum for sub-bass, high-air blend, Wiener cap, and -x pass.
            self.mix_backup.copy_from_slice(input_spec);

            // UVR spec: zero bins 0, 1, 2 before running MDX-Net.
            let zero_bins = 3.min(dim_f);
            for c in 0..4 {
                let base = c * plane;
                input_spec[base..base + zero_bins * dim_t].fill(0.0);
            }
        }

        // 2. MNN FP16 inference (single-pass + zero-input bias cancel, OR UVR5 2-pass phase inversion)
        if deep_clean {
            let ok1 = unsafe { mnn_run(self.ctx.0.as_ptr()) != 0 };
            if !ok1 {
                return false;
            }
            self.pos_output.resize(self.elements, 0.0);
            {
                let out_pos = unsafe { std::slice::from_raw_parts(self.output_ptr.as_ptr(), self.elements) };
                for (dst, &src) in self.pos_output.iter_mut().zip(out_pos.iter()) {
                    *dst = if src.is_finite() { src } else { 0.0 };
                }
            }
            // Prepare phase-inverted input `-x` (with bins 0..3 zeroed).
            {
                let input_spec = unsafe { std::slice::from_raw_parts_mut(self.input_ptr.as_ptr(), self.elements) };
                for (dst, &src) in input_spec.iter_mut().zip(self.mix_backup.iter()) {
                    *dst = -src;
                }
                let zero_bins = 3.min(dim_f);
                for c in 0..4 {
                    let base = c * plane;
                    input_spec[base..base + zero_bins * dim_t].fill(0.0);
                }
            }
            let ok2 = unsafe { mnn_run(self.ctx.0.as_ptr()) != 0 };
            if !ok2 {
                return false;
            }
            let output_spec = unsafe { std::slice::from_raw_parts_mut(self.output_ptr.as_ptr(), self.elements) };
            for i in 0..self.elements {
                let neg = if output_spec[i].is_finite() { output_spec[i] } else { 0.0 };
                output_spec[i] = 0.5 * (self.pos_output[i] - neg);
            }
        } else {
            let ok = unsafe { mnn_run(self.ctx.0.as_ptr()) != 0 };
            if !ok {
                return false;
            }
            let output_spec = unsafe { std::slice::from_raw_parts_mut(self.output_ptr.as_ptr(), self.elements) };
            // Sanitize + cancel calibrated Conv/InstanceNorm carrier bias (0 ms extra inference cost).
            if self.bias_2d_dim_t == dim_t && self.bias_2d.len() == self.elements {
                for i in 0..self.elements {
                    let v = output_spec[i];
                    output_spec[i] = if v.is_finite() { v - self.bias_2d[i] } else { 0.0 };
                }
            } else if self.bias_1d.len() == 4 * dim_f {
                for c in 0..4 {
                    let c_base = c * plane;
                    for f in 0..dim_f {
                        let b = self.bias_1d[c * dim_f + f];
                        let row = &mut output_spec[c_base + f * dim_t..c_base + (f + 1) * dim_t];
                        for v in row.iter_mut() {
                            *v = if v.is_finite() { *v - b } else { 0.0 };
                        }
                    }
                }
            } else {
                for v in output_spec.iter_mut() {
                    if !v.is_finite() {
                        *v = 0.0;
                    }
                }
            }
        }

        let output_spec = unsafe { std::slice::from_raw_parts_mut(self.output_ptr.as_ptr(), self.elements) };
        let comp = self.compensate;

        // 3. Always-on per-bin Complex Wiener spectral energy cap & soft silence-floor gate:
        //    physically prevents any hallucinated high-pitched tone ("pitido") above the input mix
        //    or in quiet/silent frequency bins across both models.
        let ref_mag = (self.stft.n_fft as f32) * 0.25;
        let floor_mag = ref_mag * 1.6e-4; // ~ -76 dBFS bin noise floor
        let cap_ratio = if self.outputs_vocals { 1.08f32 } else { 1.12f32 };
        condition_spectrum_wiener(
            output_spec,
            &self.mix_backup,
            dim_f,
            dim_t,
            comp,
            cap_ratio,
            floor_mag,
        );

        let sub_lo = self.sub_lo_bin;
        let sub_hi = self.sub_hi_bin;

        // 4. Band-edge smoothness, sub-bass preservation (< 70 Hz), and ultra-high air restoration
        if self.outputs_vocals {
            // Model predicts vocals: `inst = mix - predicted_vocals` (already scaled by `comp`).
            if preserve_bass_air {
                // Protect sub-bass (< 68 Hz 100%, cosine blend 68..96 Hz) so kicks & 808s stay punchy.
                let sub_span = (sub_hi - sub_lo).max(1) as f32;
                let hi_lo = self.vocal_hi_lo_bin;
                let hi_hi = self.vocal_hi_hi_bin;
                let hi_span = (hi_hi - hi_lo).max(1) as f32;
                for c in 0..4 {
                    let base = c * plane;
                    output_spec[base..base + sub_lo * dim_t].fill(0.0);
                    for f in sub_lo..sub_hi {
                        let frac = (f - sub_lo) as f32 / sub_span;
                        let w_vocal = 0.5 * (1.0 - (std::f32::consts::PI * frac).cos());
                        let row = &mut output_spec[base + f * dim_t..base + (f + 1) * dim_t];
                        for v in row.iter_mut() {
                            *v *= w_vocal;
                        }
                    }
                    // Smoothly taper vocal subtraction to 0 above 12.2..13.5 kHz so cymbals/air
                    // are 100% original and edge-bin carrier tones cannot enter the mix.
                    for f in hi_lo..hi_hi {
                        let frac = (f - hi_lo) as f32 / hi_span;
                        let w_vocal = 0.5 * (1.0 + (std::f32::consts::PI * frac).cos());
                        let row = &mut output_spec[base + f * dim_t..base + (f + 1) * dim_t];
                        for v in row.iter_mut() {
                            *v *= w_vocal;
                        }
                    }
                    if hi_hi < dim_f {
                        output_spec[base + hi_hi * dim_t..base + dim_f * dim_t].fill(0.0);
                    }
                }
            } else {
                // Even with protection toggled off, taper top 32 bins to avoid brickwall ringing.
                let edge_lo = dim_f.saturating_sub(32);
                let edge_span = (dim_f - edge_lo).max(1) as f32;
                for c in 0..4 {
                    let base = c * plane;
                    for f in edge_lo..dim_f {
                        let frac = (f - edge_lo) as f32 / edge_span;
                        let w = 0.5 * (1.0 + (std::f32::consts::PI * frac).cos());
                        let row = &mut output_spec[base + f * dim_t..base + (f + 1) * dim_t];
                        for v in row.iter_mut() {
                            *v *= w;
                        }
                    }
                }
            }

            self.stft.inverse(output_spec, &mut self.out_l, &mut self.out_r);

            for i in 0..n {
                let l = soft_limit(self.mix_l[i] - self.out_l[i]);
                let r = soft_limit(self.mix_r[i] - self.out_r[i]);
                out_inst_stereo[i * 2] = (l * 32767.0).round().clamp(-32768.0, 32767.0) as i16;
                out_inst_stereo[i * 2 + 1] = (r * 32767.0).round().clamp(-32768.0, 32767.0) as i16;
            }
        } else {
            // Model predicts instrumental directly (e.g. Kim_Inst_fp16):
            if preserve_bass_air {
                // 1) Restore sub-bass (< 68 Hz 100%, cosine blend 68..96 Hz) from mix_backup.
                let sub_span = (sub_hi - sub_lo).max(1) as f32;
                // 2) Smoothly blend top 48 bins (17.36..17.64 kHz) into original spectrum so the
                //    junction into restored >17.64 kHz air is completely seamless.
                let edge_lo = dim_f.saturating_sub(48).max(sub_hi);
                let edge_span = (dim_f - edge_lo).max(1) as f32;
                for c in 0..4 {
                    let base = c * plane;
                    output_spec[base..base + sub_lo * dim_t]
                        .copy_from_slice(&self.mix_backup[base..base + sub_lo * dim_t]);
                    for f in sub_lo..sub_hi {
                        let frac = (f - sub_lo) as f32 / sub_span;
                        let w_model = 0.5 * (1.0 - (std::f32::consts::PI * frac).cos());
                        let w_dry = 1.0 - w_model;
                        let off = base + f * dim_t;
                        for t in 0..dim_t {
                            output_spec[off + t] =
                                self.mix_backup[off + t] * w_dry + output_spec[off + t] * w_model;
                        }
                    }
                    for f in edge_lo..dim_f {
                        let frac = (f - edge_lo) as f32 / edge_span;
                        let w_dry = 0.5 * (1.0 - (std::f32::consts::PI * frac).cos());
                        let w_model = 1.0 - w_dry;
                        let off = base + f * dim_t;
                        for t in 0..dim_t {
                            output_spec[off + t] =
                                self.mix_backup[off + t] * w_dry + output_spec[off + t] * w_model;
                        }
                    }
                }
            } else {
                // Smooth 16-bin edge taper to avoid brickwall ringing when air restore is disabled.
                let edge_lo = dim_f.saturating_sub(16);
                let edge_span = (dim_f - edge_lo).max(1) as f32;
                for c in 0..4 {
                    let base = c * plane;
                    for f in edge_lo..dim_f {
                        let frac = (f - edge_lo) as f32 / edge_span;
                        let w = 0.5 * (1.0 + (std::f32::consts::PI * frac).cos());
                        let row = &mut output_spec[base + f * dim_t..base + (f + 1) * dim_t];
                        for v in row.iter_mut() {
                            *v *= w;
                        }
                    }
                }
            }

            let air_opt = if capture_air {
                Some(self.air_backup.as_slice())
            } else {
                None
            };
            self.stft
                .inverse_with_air(output_spec, air_opt, &mut self.out_l, &mut self.out_r);

            for i in 0..n {
                let l = soft_limit(self.out_l[i]);
                let r = soft_limit(self.out_r[i]);
                out_inst_stereo[i * 2] = (l * 32767.0).round().clamp(-32768.0, 32767.0) as i16;
                out_inst_stereo[i * 2 + 1] = (r * 32767.0).round().clamp(-32768.0, 32767.0) as i16;
            }
        }
        true
    }
}

/// Scales `output_spec` by `comp` and applies a per-bin complex Wiener energy bound
/// (`|out| <= cap_ratio * |mix|`) plus a smooth noise-floor gate below `floor_mag`.
/// Eliminates hallucinated MDX-Net carrier tones in silent/quiet bins at near-zero CPU cost.
pub(crate) fn condition_spectrum_wiener(
    output_spec: &mut [f32],
    mix_spec: &[f32],
    dim_f: usize,
    dim_t: usize,
    comp: f32,
    cap_ratio: f32,
    floor_mag: f32,
) {
    let plane = dim_f * dim_t;
    let cap_ratio2 = cap_ratio * cap_ratio;
    let floor_mag2 = floor_mag * floor_mag;
    let inv_floor2 = if floor_mag2 > 1e-18 { 1.0 / floor_mag2 } else { 0.0 };

    for idx in 0..plane {
        // Left channel: planes 0 (re), 1 (im)
        {
            let mr = mix_spec[idx];
            let mi = mix_spec[plane + idx];
            let m2 = mr * mr + mi * mi;
            let mut or = output_spec[idx] * comp;
            let mut oi = output_spec[plane + idx] * comp;
            let o2 = or * or + oi * oi;
            if o2 > cap_ratio2 * m2 && o2 > 1e-18 {
                let s = cap_ratio * (m2 / o2).sqrt();
                or *= s;
                oi *= s;
            }
            if m2 < floor_mag2 {
                let g = m2 * inv_floor2;
                or *= g;
                oi *= g;
            }
            output_spec[idx] = or;
            output_spec[plane + idx] = oi;
        }
        // Right channel: planes 2 (re), 3 (im)
        {
            let i_re = 2 * plane + idx;
            let i_im = 3 * plane + idx;
            let mr = mix_spec[i_re];
            let mi = mix_spec[i_im];
            let m2 = mr * mr + mi * mi;
            let mut or = output_spec[i_re] * comp;
            let mut oi = output_spec[i_im] * comp;
            let o2 = or * or + oi * oi;
            if o2 > cap_ratio2 * m2 && o2 > 1e-18 {
                let s = cap_ratio * (m2 / o2).sqrt();
                or *= s;
                oi *= s;
            }
            if m2 < floor_mag2 {
                let g = m2 * inv_floor2;
                or *= g;
                oi *= g;
            }
            output_spec[i_re] = or;
            output_spec[i_im] = oi;
        }
    }
}

/// Persistent streaming windowed-sinc resampler for decoding arbitrary-rate PCM into 44.1 kHz stereo.
pub struct StreamResampler {
    in_rate: u32,
    table: SincTable,
    hist_l: Vec<f32>,
    hist_r: Vec<f32>,
    read_pos: f64,
}

impl StreamResampler {
    pub fn new(in_rate: u32) -> Self {
        let rate = in_rate.clamp(8_000, 384_000);
        let ratio = 44_100.0 / (rate as f64);
        let fc = if ratio < 1.0 { 0.45 * ratio } else { 0.46 };
        Self {
            in_rate: rate,
            table: SincTable::new(fc),
            hist_l: Vec::with_capacity(8192),
            hist_r: Vec::with_capacity(8192),
            read_pos: 0.0,
        }
    }

    pub fn reset(&mut self, in_rate: u32) {
        let rate = in_rate.clamp(8_000, 384_000);
        if rate != self.in_rate {
            self.in_rate = rate;
            let ratio = 44_100.0 / (rate as f64);
            let fc = if ratio < 1.0 { 0.45 * ratio } else { 0.46 };
            self.table = SincTable::new(fc);
        }
        self.hist_l.clear();
        self.hist_r.clear();
        self.read_pos = 0.0;
    }

    pub fn process_i16(
        &mut self,
        in_pcm: &[i16],
        in_frames: usize,
        in_channels: usize,
        out_stereo: &mut [i16],
    ) -> usize {
        if in_frames == 0 || !(1..=2).contains(&in_channels) {
            return 0;
        }
        let max_out = out_stereo.len() / 2;
        if self.in_rate == 44_100 {
            let n = in_frames.min(max_out);
            if in_channels == 2 {
                out_stereo[..n * 2].copy_from_slice(&in_pcm[..n * 2]);
            } else {
                for i in 0..n {
                    let s = in_pcm[i];
                    out_stereo[i * 2] = s;
                    out_stereo[i * 2 + 1] = s;
                }
            }
            return n;
        }

        const INV16: f32 = 1.0 / 32768.0;
        self.hist_l.reserve(in_frames);
        self.hist_r.reserve(in_frames);
        if in_channels == 2 {
            for i in 0..in_frames {
                self.hist_l.push((in_pcm[i * 2] as f32) * INV16);
                self.hist_r.push((in_pcm[i * 2 + 1] as f32) * INV16);
            }
        } else {
            for i in 0..in_frames {
                let v = (in_pcm[i] as f32) * INV16;
                self.hist_l.push(v);
                self.hist_r.push(v);
            }
        }

        let step = (self.in_rate as f64) / 44_100.0;
        let margin = 9.0f64;
        let avail = self.hist_l.len() as f64;
        let mut written = 0usize;
        while written < max_out && self.read_pos + margin < avail {
            let (l, r) = self
                .table
                .sample_stereo(&self.hist_l, &self.hist_r, self.read_pos);
            out_stereo[written * 2] = (soft_limit(l) * 32767.0).round().clamp(-32768.0, 32767.0) as i16;
            out_stereo[written * 2 + 1] = (soft_limit(r) * 32767.0).round().clamp(-32768.0, 32767.0) as i16;
            self.read_pos += step;
            written += 1;
        }

        let keep_before = 10usize;
        let drop_count = (self.read_pos.floor() as usize).saturating_sub(keep_before);
        if drop_count > 0 && drop_count < self.hist_l.len() {
            self.hist_l.drain(..drop_count);
            self.hist_r.drain(..drop_count);
            self.read_pos -= drop_count as f64;
        }
        written
    }
}

/// Real-time playback mixer that blends ExoPlayer's live PCM with the pre-separated 44.1 kHz
/// instrumental window using windowed-sinc resampling, sample-accurate cross-correlation alignment,
/// and smooth click-free fades.
pub struct RealtimeMixer {
    out_rate: u32,
    sinc: SincTable,
    current_gain: f32,
    wet_fade: f32,
    lag_samples: f64,
    target_lag: f64,
    lag_locked: bool,
    align_attempts: u32,
    probe_dry: Vec<f32>,
    probe_start_44k: f64,
    probe_active: bool,
}

impl RealtimeMixer {
    pub fn new() -> Self {
        Self {
            out_rate: 44_100,
            sinc: SincTable::new(0.46),
            current_gain: 1.0,
            wet_fade: 0.0,
            lag_samples: 0.0,
            target_lag: 0.0,
            lag_locked: false,
            align_attempts: 0,
            probe_dry: Vec::with_capacity(4096),
            probe_start_44k: 0.0,
            probe_active: false,
        }
    }

    pub fn reset(&mut self) {
        self.wet_fade = 0.0;
        self.lag_samples = 0.0;
        self.target_lag = 0.0;
        self.lag_locked = false;
        self.align_attempts = 0;
        self.probe_dry.clear();
        self.probe_active = false;
    }

    fn ensure_rate(&mut self, rate: u32) {
        if rate == self.out_rate || rate == 0 {
            return;
        }
        self.out_rate = rate;
        let ratio = (rate as f64) / 44_100.0;
        let fc = if ratio < 1.0 { 0.45 * ratio } else { 0.46 };
        self.sinc = SincTable::new(fc);
    }

    pub fn mix<T: PcmSample>(
        &mut self,
        pcm: &mut [T],
        channels: usize,
        sample_rate: u32,
        nominal_start_44k: f64,
        inst_window: &[i16],
        window_start_44k: i64,
        target_gain: f32,
    ) {
        if channels == 0 || channels > 2 || sample_rate < 8_000 || sample_rate > 384_000 {
            return;
        }
        self.ensure_rate(sample_rate);
        let frames = pcm.len() / channels;
        if frames == 0 {
            return;
        }

        let inst_frames = inst_window.len() / 2;
        let step_44k = 44_100.0 / (sample_rate as f64);

        if inst_frames >= 2400 && !self.lag_locked && self.align_attempts < 8 {
            const PROBE_LEN: usize = 1536;
            if !self.probe_active {
                self.probe_dry.clear();
                self.probe_start_44k = nominal_start_44k;
                self.probe_active = true;
            }
            let expected_end = self.probe_start_44k + self.probe_dry.len() as f64;
            if (nominal_start_44k - expected_end).abs() > 256.0 {
                self.probe_dry.clear();
                self.probe_start_44k = nominal_start_44k;
            }
            let out_n = ((frames as f64) * step_44k).floor() as usize;
            let need = PROBE_LEN.saturating_sub(self.probe_dry.len());
            let take = out_n.min(need);
            for k in 0..take {
                let src_f = ((k as f64) / step_44k).min((frames - 1) as f64);
                let i0 = src_f as usize;
                let frac = (src_f - i0 as f64) as f32;
                let i1 = (i0 + 1).min(frames - 1);
                let m0 = if channels == 2 {
                    0.5 * (pcm[i0 * 2].to_f32() + pcm[i0 * 2 + 1].to_f32())
                } else {
                    pcm[i0].to_f32()
                };
                let m1 = if channels == 2 {
                    0.5 * (pcm[i1 * 2].to_f32() + pcm[i1 * 2 + 1].to_f32())
                } else {
                    pcm[i1].to_f32()
                };
                self.probe_dry.push(m0 + (m1 - m0) * frac);
            }
            if self.probe_dry.len() >= PROBE_LEN {
                let base_rel = (self.probe_start_44k.round() as i64) - window_start_44k;
                let max_lag = 1200usize.min(base_rel.max(0) as usize);
                if base_rel >= 256
                    && max_lag >= 256
                    && (base_rel as usize) + PROBE_LEN + max_lag < inst_frames
                {
                    let mut inst_mono = Vec::with_capacity(inst_frames);
                    const INV16: f32 = 0.5 / 32768.0;
                    for j in 0..inst_frames {
                        inst_mono.push(
                            (inst_window[j * 2] as f32 + inst_window[j * 2 + 1] as f32) * INV16,
                        );
                    }
                    let (lag, corr) = find_alignment_lag(
                        &self.probe_dry,
                        &inst_mono,
                        base_rel as usize,
                        max_lag,
                    );
                    self.align_attempts += 1;
                    if corr >= 0.52 {
                        self.target_lag = lag as f64;
                        if self.wet_fade < 0.05 {
                            self.lag_samples = self.target_lag;
                        }
                        self.lag_locked = true;
                    }
                }
                self.probe_dry.clear();
                self.probe_active = false;
            }
        }

        let gain_step = 1.0 / (0.020 * sample_rate as f32);
        let fade_step = 1.0 / (0.025 * sample_rate as f32);
        let lag_slew = 1.0 / (0.030 * sample_rate as f64);

        const INV16: f32 = 1.0 / 32768.0;
        let exact_44k = sample_rate == 44_100;

        for i in 0..frames {
            self.current_gain += (target_gain - self.current_gain) * gain_step;
            self.lag_samples += (self.target_lag - self.lag_samples) * lag_slew;

            let pos_44k = nominal_start_44k + (i as f64) * step_44k + self.lag_samples;
            let rel = pos_44k - (window_start_44k as f64);
            let available = inst_frames > 0 && rel >= 0.0 && rel < (inst_frames.saturating_sub(1)) as f64;

            if available {
                self.wet_fade = (self.wet_fade + fade_step).min(1.0);
            } else {
                self.wet_fade = (self.wet_fade - fade_step).max(0.0);
            }

            let weight = self.wet_fade * (1.0 - self.current_gain).clamp(0.0, 1.0);
            if weight <= 1e-5 || !available {
                continue;
            }

            let (inst_l, inst_r) = if exact_44k && (rel - rel.round()).abs() < 1e-4 {
                let idx = (rel.round() as usize).min(inst_frames - 1);
                (
                    (inst_window[idx * 2] as f32) * INV16,
                    (inst_window[idx * 2 + 1] as f32) * INV16,
                )
            } else {
                self.sinc.sample_interleaved_i16(inst_window, rel)
            };

            if channels == 2 {
                let dl = pcm[i * 2].to_f32();
                let dr = pcm[i * 2 + 1].to_f32();
                pcm[i * 2] = T::from_f32(soft_limit(dl + (inst_l - dl) * weight));
                pcm[i * 2 + 1] = T::from_f32(soft_limit(dr + (inst_r - dr) * weight));
            } else {
                let dm = pcm[i].to_f32();
                let im = 0.5 * (inst_l + inst_r);
                pcm[i] = T::from_f32(soft_limit(dm + (im - dm) * weight));
            }
        }
    }
}

pub trait PcmSample: Copy {
    fn to_f32(self) -> f32;
    fn from_f32(v: f32) -> Self;
}

impl PcmSample for f32 {
    #[inline(always)]
    fn to_f32(self) -> f32 {
        self
    }
    #[inline(always)]
    fn from_f32(v: f32) -> Self {
        v.clamp(-1.0, 1.0)
    }
}

impl PcmSample for i16 {
    #[inline(always)]
    fn to_f32(self) -> f32 {
        (self as f32) / 32768.0
    }
    #[inline(always)]
    fn from_f32(v: f32) -> Self {
        (v.clamp(-1.0, 1.0) * 32767.0).round() as i16
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn wiener_conditioning_crushes_silent_whine_while_preserving_music() {
        let dim_f = 16usize;
        let dim_t = 8usize;
        let plane = dim_f * dim_t;
        let mut mix = vec![0.0f32; 4 * plane];
        let mut out = vec![0.0f32; 4 * plane];

        // Bin 3: real musical instrument (mag = 400.0)
        for t in 0..dim_t {
            let idx = 3 * dim_t + t;
            mix[idx] = 400.0;
            mix[2 * plane + idx] = 400.0;
            out[idx] = 380.0;
            out[2 * plane + idx] = 380.0;
        }
        // Bin 12: pure silence in mix, loud hallucinated 15 kHz pitido (mag = 12.0) in model output!
        for t in 0..dim_t {
            let idx = 12 * dim_t + t;
            out[idx] = 12.0;
            out[plane + idx] = -5.0;
            out[2 * plane + idx] = 12.0;
            out[3 * plane + idx] = 5.0;
        }

        condition_spectrum_wiener(&mut out, &mix, dim_f, dim_t, 1.02, 1.12, 0.3);

        // Music bin preserved at ~380 * 1.02 = 387.6
        let music_mag = out[3 * dim_t].abs();
        assert!((music_mag - 387.6).abs() < 1e-2, "music_mag={music_mag}");

        // Hallucinated silent pitido crushed completely to 0.0
        for t in 0..dim_t {
            let idx = 12 * dim_t + t;
            assert!(out[idx].abs() < 1e-6, "pitido not crushed: {}", out[idx]);
            assert!(out[2 * plane + idx].abs() < 1e-6, "pitido R not crushed: {}", out[2 * plane + idx]);
        }
    }
}
