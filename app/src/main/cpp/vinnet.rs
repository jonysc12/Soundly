//! Native Rust vocal separation crate (`libvinnet_core.a`).
//!
//! Exports C FFI entrypoints for:
//! - Non-causal MDX-Net ONNX inference (`MdxSession`) with XNNPACK & sub-bass preservation
//! - Windowed-sinc 16-tap Blackman-Harris streaming resampler (`StreamResampler`)
//! - Real-time cross-correlation aligned PCM mixer (`RealtimeMixer`)

mod mdx_engine;
mod mdx_fft;
mod vocal_dsp;

use mdx_engine::{MdxSession, RealtimeMixer, StreamResampler};
use std::ffi::{c_char, c_int, CStr};

extern "C" {
    fn mnn_pin_worker_thread();
}

#[no_mangle]
pub unsafe extern "C" fn mdx_pin_worker_thread() {
    mnn_pin_worker_thread();
}

#[no_mangle]
pub unsafe extern "C" fn mdx_session_create(
    path: *const c_char,
    threads: c_int,
    n_fft: c_int,
    hop: c_int,
    dim_f: c_int,
    dim_t: c_int,
    compensate: f32,
    outputs_vocals: c_int,
) -> *mut MdxSession {
    if n_fft <= 0 || hop <= 0 || dim_f <= 0 || dim_t <= 1 {
        return std::ptr::null_mut();
    }
    match MdxSession::create(
        path,
        threads,
        n_fft as usize,
        hop as usize,
        dim_f as usize,
        dim_t as usize,
        compensate,
        outputs_vocals != 0,
    ) {
        Some(session) => Box::into_raw(Box::new(session)),
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub unsafe extern "C" fn mdx_session_destroy(session: *mut MdxSession) {
    if !session.is_null() {
        drop(Box::from_raw(session));
    }
}

#[no_mangle]
pub unsafe extern "C" fn mdx_session_chunk_size(session: *const MdxSession) -> c_int {
    if session.is_null() {
        return 0;
    }
    (*session).chunk_size() as c_int
}

#[no_mangle]
pub unsafe extern "C" fn mdx_session_xnnpack_active(session: *const MdxSession) -> c_int {
    if session.is_null() {
        return 0;
    }
    if (*session).xnnpack_active() { 1 } else { 0 }
}

#[no_mangle]
pub unsafe extern "C" fn mdx_session_set_dim_t(session: *mut MdxSession, new_dim_t: c_int) -> c_int {
    if session.is_null() || new_dim_t < 32 {
        return 0;
    }
    if (*session).set_dim_t(new_dim_t as usize) { 1 } else { 0 }
}

#[no_mangle]
pub unsafe extern "C" fn mdx_session_calibrate_bias(
    session: *mut MdxSession,
    bias_path: *const c_char,
    allow_run: c_int,
) -> c_int {
    if session.is_null() {
        return 0;
    }
    let path_opt = if bias_path.is_null() {
        None
    } else {
        CStr::from_ptr(bias_path).to_str().ok().filter(|s| !s.is_empty())
    };
    if (*session).load_or_calibrate_bias(path_opt, allow_run != 0) {
        1
    } else {
        0
    }
}

#[no_mangle]
pub unsafe extern "C" fn mdx_session_process_i16(
    session: *mut MdxSession,
    mix_stereo: *const i16,
    out_inst_stereo: *mut i16,
    frames: usize,
    deep_clean: c_int,
    preserve_bass_air: c_int,
) -> c_int {
    if session.is_null() || mix_stereo.is_null() || out_inst_stereo.is_null() {
        return 0;
    }
    let s = &mut *session;
    if frames < s.chunk_size() {
        return 0;
    }
    let in_slice = std::slice::from_raw_parts(mix_stereo, frames * 2);
    let out_slice = std::slice::from_raw_parts_mut(out_inst_stereo, frames * 2);
    if s.process_chunk_i16(in_slice, out_slice, deep_clean != 0, preserve_bass_air != 0) {
        1
    } else {
        0
    }
}

#[no_mangle]
pub extern "C" fn vocal_resampler_create(in_rate: u32) -> *mut StreamResampler {
    Box::into_raw(Box::new(StreamResampler::new(in_rate)))
}

#[no_mangle]
pub unsafe extern "C" fn vocal_resampler_destroy(r: *mut StreamResampler) {
    if !r.is_null() {
        drop(Box::from_raw(r));
    }
}

#[no_mangle]
pub unsafe extern "C" fn vocal_resampler_reset(r: *mut StreamResampler, in_rate: u32) {
    if !r.is_null() {
        (*r).reset(in_rate);
    }
}

#[no_mangle]
pub unsafe extern "C" fn vocal_resampler_process_i16(
    r: *mut StreamResampler,
    in_pcm: *const i16,
    in_frames: usize,
    in_channels: usize,
    out_stereo: *mut i16,
    out_capacity_frames: usize,
) -> c_int {
    if r.is_null() || in_pcm.is_null() || out_stereo.is_null() || in_frames == 0 || out_capacity_frames == 0 {
        return 0;
    }
    let in_slice = std::slice::from_raw_parts(in_pcm, in_frames * in_channels);
    let out_slice = std::slice::from_raw_parts_mut(out_stereo, out_capacity_frames * 2);
    (*r).process_i16(in_slice, in_frames, in_channels, out_slice) as c_int
}

#[no_mangle]
pub extern "C" fn vocal_mixer_create() -> *mut RealtimeMixer {
    Box::into_raw(Box::new(RealtimeMixer::new()))
}

#[no_mangle]
pub unsafe extern "C" fn vocal_mixer_destroy(m: *mut RealtimeMixer) {
    if !m.is_null() {
        drop(Box::from_raw(m));
    }
}

#[no_mangle]
pub unsafe extern "C" fn vocal_mixer_reset(m: *mut RealtimeMixer) {
    if !m.is_null() {
        (*m).reset();
    }
}

#[no_mangle]
pub unsafe extern "C" fn vocal_mixer_mix(
    m: *mut RealtimeMixer,
    samples: *mut u8,
    sample_count: usize,
    channels: usize,
    sample_rate: u32,
    float_pcm: c_int,
    nominal_start_44k: f64,
    inst_window: *const i16,
    inst_frames: usize,
    window_start_44k: i64,
    target_gain: f32,
) {
    if m.is_null() || samples.is_null() || sample_count == 0 || !target_gain.is_finite() {
        return;
    }
    let inst_slice = if !inst_window.is_null() && inst_frames > 0 {
        std::slice::from_raw_parts(inst_window, inst_frames * 2)
    } else {
        &[]
    };
    let gain = target_gain.clamp(0.0, 1.0);
    if float_pcm != 0 {
        let pcm = std::slice::from_raw_parts_mut(samples.cast::<f32>(), sample_count);
        (*m).mix(
            pcm,
            channels,
            sample_rate,
            nominal_start_44k,
            inst_slice,
            window_start_44k,
            gain,
        );
    } else {
        let pcm = std::slice::from_raw_parts_mut(samples.cast::<i16>(), sample_count);
        (*m).mix(
            pcm,
            channels,
            sample_rate,
            nominal_start_44k,
            inst_slice,
            window_start_44k,
            gain,
        );
    }
}
