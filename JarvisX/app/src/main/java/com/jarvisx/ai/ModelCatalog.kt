package com.jarvisx.ai

/**
 * Models offered for download. All come from the model authors' official Hugging Face repositories
 * (Qwen = Alibaba Qwen team, Gemma = Google via ggml-org's official conversions). Sizes are approximate;
 * the real size is read from the server before the user confirms.
 */
data class ModelSpec(
    val id: String,
    val name: String,
    val url: String,
    val approxMb: Int,
    val minRamMb: Int,
    val profile: String,
    val note: String,
)

object ModelCatalog {
    val models = listOf(
        ModelSpec("qwen2.5-0.5b", "Qwen2.5 0.5B Instruct (Q4_K_M)",
            "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
            400, 2000, "Lightweight", "Fast on any phone. Basic answers, OK for grammar help."),
        ModelSpec("qwen2.5-1.5b", "Qwen2.5 1.5B Instruct (Q4_K_M)",
            "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            1100, 4000, "Balanced", "Good conversation and English correction. Recommended for 6-8 GB phones."),
        ModelSpec("gemma-3-1b", "Gemma 3 1B Instruct (Q4_K_M)",
            "https://huggingface.co/ggml-org/gemma-3-1b-it-GGUF/resolve/main/gemma-3-1b-it-Q4_K_M.gguf",
            800, 3000, "Balanced", "Google Gemma 3. Use under the Gemma terms of use."),
        ModelSpec("qwen2.5-3b", "Qwen2.5 3B Instruct (Q4_K_M)",
            "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
            2100, 7000, "Advanced", "Best quality here. Needs 8 GB+ RAM; slower."),
    )
    val allowedHosts = setOf("huggingface.co", "cdn-lfs.huggingface.co", "cdn-lfs-us-1.huggingface.co", "cas-bridge.xethub.hf.co")
}
