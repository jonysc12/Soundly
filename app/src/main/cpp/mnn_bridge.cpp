// C++ bridge to Alibaba MNN 3.6.2 (ARMv8.2 native FP16 + Winograd + Big/Prime CPU pinning)
// for ultra-fast, low-heat MDX-Net vocal separation with dynamic dim_t resizing (64/96/128 <-> 256).
#include <MNN/Interpreter.hpp>
#include <MNN/Tensor.hpp>
#include <android/log.h>
#include <algorithm>
#include <sched.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <vector>

struct MnnContext {
    MNN::Interpreter *net = nullptr;
    MNN::Session *sess = nullptr;
    MNN::Tensor *in_tensor = nullptr;
    MNN::Tensor *out_tensor = nullptr;
    MNN::Tensor *host_in = nullptr;
    MNN::Tensor *host_out = nullptr;
    int dim_f = 0;
    int dim_t = 0;
    size_t elements = 0;
};

namespace {

struct CoreInfo {
    int id;
    long max_freq;
};

// Detects performance cores (>= 65% of max SoC clock) ordered Prime -> Big,
// preventing MNN worker barriers from stalling on slow efficiency cores (e.g. A520).
int detect_fast_cores(int *out_ids, int max_out) {
    std::vector<CoreInfo> cores;
    cores.reserve(16);
    long global_max = 0;
    for (int cpu = 0; cpu < 16; ++cpu) {
        char path[96];
        snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpufreq/cpuinfo_max_freq", cpu);
        FILE *f = fopen(path, "r");
        if (!f) continue;
        long freq = 0;
        if (fscanf(f, "%ld", &freq) == 1 && freq > 0) {
            cores.push_back({cpu, freq});
            if (freq > global_max) global_max = freq;
        }
        fclose(f);
    }
    if (cores.empty() || global_max <= 0) return 0;

    long threshold = (global_max * 65L) / 100L;
    std::vector<CoreInfo> fast;
    for (const auto &c : cores) {
        if (c.max_freq >= threshold) fast.push_back(c);
    }
    std::sort(fast.begin(), fast.end(), [](const CoreInfo &a, const CoreInfo &b) {
        if (a.max_freq != b.max_freq) return a.max_freq > b.max_freq;
        return a.id > b.id;
    });

    int count = 0;
    for (const auto &c : fast) {
        if (count >= max_out) break;
        out_ids[count++] = c.id;
    }
    return count;
}

} // namespace

extern "C" {

int mnn_available(void) {
    return 1;
}

void mnn_pin_worker_thread(void) {
    int fast[16];
    int n = detect_fast_cores(fast, 16);
    if (n <= 0) return;
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; ++i) {
        CPU_SET(fast[i], &set);
    }
    sched_setaffinity(0, sizeof(set), &set);
}

MnnContext *mnn_open(const char *path, int threads, int dim_f, int dim_t) {
    if (!path || dim_f <= 0 || dim_t <= 0) return nullptr;
    if (threads < 1) threads = 1;
    if (threads > 6) threads = 6;

    mnn_pin_worker_thread();

    MNN::Interpreter *net = MNN::Interpreter::createFromFile(path);
    if (!net) {
        __android_log_print(ANDROID_LOG_ERROR, "SoundlyVocal", "MNN createFromFile failed: %s", path);
        return nullptr;
    }

    // Reuse static feature-map allocations across resizes and fuse Winograd Conv2D tiles.
    net->setSessionMode(MNN::Interpreter::Session_Memory_Cache);
    net->setSessionHint(MNN::Interpreter::WINOGRAD_MEMORY_LEVEL, 3);

    int fast_cores[16];
    int fast_count = detect_fast_cores(fast_cores, 16);
    int pin_count = (fast_count >= 2) ? std::min(threads, fast_count) : 0;
    if (pin_count > 0) {
        net->setSessionHint(MNN::Interpreter::CPU_CORE_IDS, fast_cores, (size_t)pin_count);
    }

    MNN::ScheduleConfig cfg;
    cfg.type = MNN_FORWARD_CPU;
    cfg.numThread = (pin_count > 0) ? pin_count : threads;
    MNN::BackendConfig bcfg;
    // Precision_Low enables native ARMv8.2 FP16 SIMD kernels (8-12x faster & cooler than FP32).
    bcfg.precision = MNN::BackendConfig::Precision_Low;
    bcfg.power = MNN::BackendConfig::Power_High;
    bcfg.memory = MNN::BackendConfig::Memory_Normal;
    cfg.backendConfig = &bcfg;

    MNN::Session *sess = net->createSession(cfg);
    if (!sess) {
        __android_log_print(ANDROID_LOG_ERROR, "SoundlyVocal", "MNN createSession failed");
        delete net;
        return nullptr;
    }

    MNN::Tensor *in = net->getSessionInput(sess, nullptr);
    MNN::Tensor *out = net->getSessionOutput(sess, nullptr);
    if (!in || !out) {
        __android_log_print(ANDROID_LOG_ERROR, "SoundlyVocal", "MNN missing input/output tensor");
        net->releaseSession(sess);
        delete net;
        return nullptr;
    }

    auto shape = in->shape();
    if (shape.size() != 4 || shape[0] != 1 || shape[1] != 4 || shape[2] != dim_f || shape[3] != dim_t) {
        net->resizeTensor(in, {1, 4, dim_f, dim_t});
        net->resizeSession(sess);
        shape = in->shape();
        if (shape.size() != 4 || shape[1] != 4 || shape[2] != dim_f || shape[3] != dim_t) {
            __android_log_print(
                ANDROID_LOG_ERROR,
                "SoundlyVocal",
                "MNN shape mismatch: expected [1,4,%d,%d]",
                dim_f,
                dim_t
            );
            net->releaseSession(sess);
            delete net;
            return nullptr;
        }
    }

    auto *host_in = new MNN::Tensor(in, MNN::Tensor::CAFFE);
    auto *host_out = new MNN::Tensor(out, MNN::Tensor::CAFFE);
    size_t expected = (size_t)4 * (size_t)dim_f * (size_t)dim_t;
    if ((size_t)host_in->elementSize() != expected || (size_t)host_out->elementSize() != expected) {
        __android_log_print(
            ANDROID_LOG_ERROR,
            "SoundlyVocal",
            "MNN element count mismatch: in=%d out=%d expected=%zu",
            host_in->elementSize(),
            host_out->elementSize(),
            expected
        );
        delete host_in;
        delete host_out;
        net->releaseSession(sess);
        delete net;
        return nullptr;
    }

    auto *ctx = new MnnContext();
    ctx->net = net;
    ctx->sess = sess;
    ctx->in_tensor = in;
    ctx->out_tensor = out;
    ctx->host_in = host_in;
    ctx->host_out = host_out;
    ctx->dim_f = dim_f;
    ctx->dim_t = dim_t;
    ctx->elements = expected;

    __android_log_print(
        ANDROID_LOG_INFO,
        "SoundlyVocal",
        "MNN FP16 Winograd session opened (threads=%d, pinnedFast=%d, shape=[1,4,%d,%d])",
        cfg.numThread,
        pin_count,
        dim_f,
        dim_t
    );
    return ctx;
}

int mnn_resize_t(MnnContext *ctx, int new_dim_t) {
    if (!ctx || !ctx->net || !ctx->sess || !ctx->in_tensor || !ctx->out_tensor || new_dim_t < 16) {
        return 0;
    }
    if (ctx->dim_t == new_dim_t) {
        return 1;
    }
    int prev_dim_t = ctx->dim_t;
    ctx->net->resizeTensor(ctx->in_tensor, {1, 4, ctx->dim_f, new_dim_t});
    ctx->net->resizeSession(ctx->sess);
    auto shape = ctx->in_tensor->shape();
    if (shape.size() != 4 || shape[2] != ctx->dim_f || shape[3] != new_dim_t) {
        __android_log_print(
            ANDROID_LOG_ERROR,
            "SoundlyVocal",
            "MNN resize_t failed for dim_t=%d",
            new_dim_t
        );
        ctx->net->resizeTensor(ctx->in_tensor, {1, 4, ctx->dim_f, prev_dim_t});
        ctx->net->resizeSession(ctx->sess);
        return 0;
    }
    auto *new_host_in = new MNN::Tensor(ctx->in_tensor, MNN::Tensor::CAFFE);
    auto *new_host_out = new MNN::Tensor(ctx->out_tensor, MNN::Tensor::CAFFE);
    size_t expected = (size_t)4 * (size_t)ctx->dim_f * (size_t)new_dim_t;
    if ((size_t)new_host_in->elementSize() != expected || (size_t)new_host_out->elementSize() != expected) {
        delete new_host_in;
        delete new_host_out;
        ctx->net->resizeTensor(ctx->in_tensor, {1, 4, ctx->dim_f, prev_dim_t});
        ctx->net->resizeSession(ctx->sess);
        return 0;
    }
    delete ctx->host_in;
    delete ctx->host_out;
    ctx->host_in = new_host_in;
    ctx->host_out = new_host_out;
    ctx->dim_t = new_dim_t;
    ctx->elements = expected;
    __android_log_print(
        ANDROID_LOG_INFO,
        "SoundlyVocal",
        "MNN session resized to [1,4,%d,%d]",
        ctx->dim_f,
        new_dim_t
    );
    return 1;
}

float *mnn_input_ptr(MnnContext *ctx) {
    return (ctx && ctx->host_in) ? ctx->host_in->host<float>() : nullptr;
}

float *mnn_output_ptr(MnnContext *ctx) {
    return (ctx && ctx->host_out) ? ctx->host_out->host<float>() : nullptr;
}

int mnn_run(MnnContext *ctx) {
    if (!ctx || !ctx->net || !ctx->sess) return 0;
    ctx->in_tensor->copyFromHostTensor(ctx->host_in);
    auto err = ctx->net->runSession(ctx->sess);
    if (err != MNN::NO_ERROR) {
        __android_log_print(ANDROID_LOG_ERROR, "SoundlyVocal", "MNN runSession error=%d", (int)err);
        return 0;
    }
    ctx->out_tensor->copyToHostTensor(ctx->host_out);
    return 1;
}

void mnn_close(MnnContext *ctx) {
    if (!ctx) return;
    delete ctx->host_in;
    delete ctx->host_out;
    if (ctx->net && ctx->sess) ctx->net->releaseSession(ctx->sess);
    delete ctx->net;
    delete ctx;
}

} // extern "C"
