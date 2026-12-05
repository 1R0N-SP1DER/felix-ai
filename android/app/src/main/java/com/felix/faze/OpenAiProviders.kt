package com.felix.faze

/** Built-in services that speak the OpenAI chat format. Each has its own key and model, set in Settings. */
object OpenAiProviders {
    data class Info(val id: String, val label: String, val base: String, val defaultModel: String)

    val all = linkedMapOf(
        "nvidia" to Info("nvidia", "NVIDIA", "https://integrate.api.nvidia.com/v1", "nvidia/nemotron-3.5-super-vl-120b-a12b"),
        // a pooled free tier: its own daily allowance, so Faze moves on to the next provider when it runs out
        // Z.ai (Zhipu GLM): the Flash models are free; the free tier allows little at once, so Faze moves on when it is busy
        "zai" to Info("zai", "Z.ai", "https://api.z.ai/api/paas/v4", "glm-4.7-flash"),
        "sambanova" to Info("sambanova", "SambaNova", "https://api.sambanova.ai/v1", "gpt-oss-120b"),
    )

    fun has(id: String): Boolean = id in all
}
