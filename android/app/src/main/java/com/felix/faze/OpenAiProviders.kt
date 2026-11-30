package com.felix.faze

/** Built-in services that speak the OpenAI chat format. Each has its own key and model, set in Settings. */
object OpenAiProviders {
    data class Info(val id: String, val label: String, val base: String, val defaultModel: String)

    val all = linkedMapOf(
        "nvidia" to Info("nvidia", "NVIDIA", "https://integrate.api.nvidia.com/v1", "nvidia/nemotron-3.5-super-vl-120b-a12b"),
        "mistral" to Info("mistral", "Mistral", "https://api.mistral.ai/v1", "mistral-small-latest"),
    )

    fun has(id: String): Boolean = id in all
}
