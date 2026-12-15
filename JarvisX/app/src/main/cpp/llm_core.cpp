#include "llm_core.h"
#include "llama.h"
#include <cstring>
#include <mutex>

static std::once_flag g_init;

static void set_tokens(llama_batch_ext *batch, const llama_token *t, int32_t n, llama_pos pos0) {
    llama_batch_ext_clear(batch);
    for (int32_t i = 0; i < n; ++i) {
        const int32_t idx = llama_batch_ext_add_token(batch, 0, t[i]);
        const llama_pos pos = pos0 + i;
        llama_batch_ext_set_pos(batch, idx, &pos);
    }
    llama_batch_ext_set_output_logits(batch, n - 1, true);
}

LlmCore::~LlmCore() { unload(); }

void LlmCore::unload() {
    if (batch_) { llama_batch_ext_free(batch_); batch_ = nullptr; }
    if (smpl_) { llama_sampler_free(smpl_); smpl_ = nullptr; }
    if (ctx_) { llama_free(ctx_); ctx_ = nullptr; }
    if (model_) { llama_model_free(model_); model_ = nullptr; }
    desc_.clear();
}

std::string LlmCore::load(const std::string &path, const LlmParams &p) {
    std::call_once(g_init, [] {
        llama_log_set([](enum ggml_log_level, const char *, void *) {}, nullptr);
        llama_backend_init();
    });
    unload();
    params_ = p;
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    model_ = llama_model_load_from_file(path.c_str(), mp);
    if (!model_) return "Model file could not be loaded (unsupported or damaged GGUF).";
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = p.n_ctx;
    cp.n_batch = p.n_ctx;
    cp.n_threads = p.n_threads;
    cp.n_threads_batch = p.n_threads;
    ctx_ = llama_init_from_model(model_, cp);
    if (!ctx_) { unload(); return "Not enough memory to create the AI context. Try a smaller model or context."; }
    smpl_ = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(smpl_, llama_sampler_init_min_p(p.min_p, 1));
    llama_sampler_chain_add(smpl_, llama_sampler_init_temp(p.temperature));
    llama_sampler_chain_add(smpl_, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    batch_ = llama_batch_ext_init(ctx_);
    char buf[256] = {0};
    llama_model_desc(model_, buf, sizeof(buf));
    desc_ = buf;
    return "";
}

void LlmCore::reset() {
    if (ctx_) llama_memory_clear(llama_get_memory(ctx_), true);
    if (smpl_) llama_sampler_reset(smpl_);
}

std::string LlmCore::description() const { return desc_; }

std::string LlmCore::chat(const std::vector<std::pair<std::string, std::string>> &messages,
                          const std::function<bool(const std::string &)> &cb, std::string &error) {
    if (!model_) { error = "No model loaded"; return ""; }
    // Stateless per call: the app sends the (trimmed) history each time, so clear the KV cache first.
    reset();
    std::vector<llama_chat_message> msgs;
    for (auto &m : messages) msgs.push_back({m.first.c_str(), m.second.c_str()});
    const char *tmpl = llama_model_chat_template(model_, nullptr);
    std::vector<char> fmt(8192);
    int len = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, fmt.data(), fmt.size());
    if (len > (int) fmt.size()) { fmt.resize(len); len = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, fmt.data(), fmt.size()); }
    std::string prompt;
    if (len < 0) {
        // Model has no usable template: fall back to a plain transcript.
        for (auto &m : messages) prompt += m.first + ": " + m.second + "\n";
        prompt += "assistant:";
    } else prompt.assign(fmt.data(), len);

    const llama_vocab *vocab = llama_model_get_vocab(model_);
    int n = -llama_tokenize(vocab, prompt.c_str(), prompt.size(), nullptr, 0, true, true);
    std::vector<llama_token> toks(n);
    if (llama_tokenize(vocab, prompt.c_str(), prompt.size(), toks.data(), toks.size(), true, true) < 0) { error = "Tokenize failed"; return ""; }
    const int n_ctx = llama_n_ctx(ctx_);
    if ((int) toks.size() + 8 >= n_ctx) { error = "Conversation is too long for this model's context. Start a new chat."; return ""; }

    std::string out;
    const llama_token *cur = toks.data();
    int n_cur = toks.size();
    llama_token tok;
    for (int i = 0; i < params_.max_tokens; ++i) {
        int used = llama_memory_seq_pos_max(llama_get_memory(ctx_), 0) + 1;
        if (used + n_cur > n_ctx) break;
        set_tokens(batch_, cur, n_cur, used);
        if (llama_process(ctx_, LLAMA_PROCESS_TYPE_DECODE, batch_) != 0) { error = "Decode failed"; break; }
        tok = llama_sampler_sample(smpl_, ctx_, -1);
        if (llama_vocab_is_eog(vocab, tok)) break;
        char buf[256];
        int k = llama_token_to_piece(vocab, tok, buf, sizeof(buf), 0, true);
        if (k < 0) { error = "Detokenize failed"; break; }
        std::string piece(buf, k);
        out += piece;
        if (!cb(piece)) break;
        cur = &tok;
        n_cur = 1;
    }
    return out;
}
