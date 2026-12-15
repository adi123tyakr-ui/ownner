// Plain C++ wrapper over llama.cpp (no JNI) so it can be tested on a desktop too.
#pragma once
#include <functional>
#include <string>
#include <vector>

struct LlmParams {
    int n_ctx = 2048;
    int n_threads = 4;
    float temperature = 0.7f;
    float min_p = 0.05f;
    int max_tokens = 512;
};

class LlmCore {
public:
    ~LlmCore();
    // Returns empty string on success, otherwise an error message.
    std::string load(const std::string &path, const LlmParams &p);
    void unload();
    bool loaded() const { return model_ != nullptr; }
    // messages: alternating role, content pairs. Streams pieces to cb; cb returns false to stop.
    std::string chat(const std::vector<std::pair<std::string, std::string>> &messages,
                     const std::function<bool(const std::string &)> &cb, std::string &error);
    void reset();
    std::string description() const;

private:
    struct llama_model *model_ = nullptr;
    struct llama_context *ctx_ = nullptr;
    struct llama_sampler *smpl_ = nullptr;
    struct llama_batch_ext *batch_ = nullptr;
    LlmParams params_;
    std::string desc_;
};
