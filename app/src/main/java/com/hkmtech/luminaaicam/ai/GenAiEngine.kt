package com.hkmtech.luminaaicam.ai

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.imagedescription.ImageDescriber
import com.google.mlkit.genai.imagedescription.ImageDescriberOptions
import com.google.mlkit.genai.imagedescription.ImageDescription
import com.google.mlkit.genai.imagedescription.ImageDescriptionRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import com.hkmtech.luminaaicam.model.GenAiCapabilityState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withContext

/**
 * On-device Generative AI engine backed by Gemini Nano (ML Kit GenAI Prompt & Image Description APIs)
 * with graceful ML Kit Vision synthesis fallback for devices without AICore support.
 */
class GenAiEngine(
    private val context: Context,
    private val photoAiProcessor: PhotoAiProcessor
) {

    private val generativeModel: GenerativeModel by lazy { Generation.getClient() }
    private val imageDescriber: ImageDescriber by lazy {
        ImageDescription.getClient(ImageDescriberOptions.builder(context).build())
    }

    suspend fun checkCapability(): GenAiCapabilityState = withContext(Dispatchers.IO) {
        val status = runCatching { generativeModel.checkStatus() }.getOrNull()
        when (status) {
            FeatureStatus.AVAILABLE -> GenAiCapabilityState(
                statusLabel = "Gemini Nano Ready (On-Device AICore)",
                isGeminiNanoAvailable = true,
                isDownloadable = false
            )
            FeatureStatus.DOWNLOADABLE -> GenAiCapabilityState(
                statusLabel = "Gemini Nano Downloadable",
                isGeminiNanoAvailable = false,
                isDownloadable = true
            )
            FeatureStatus.DOWNLOADING -> GenAiCapabilityState(
                statusLabel = "Downloading Gemini Nano...",
                isGeminiNanoAvailable = false,
                isDownloadable = false,
                isDownloading = true
            )
            else -> GenAiCapabilityState(
                statusLabel = "Hybrid On-Device Vision AI Active",
                isGeminiNanoAvailable = false,
                isDownloadable = false
            )
        }
    }

    suspend fun downloadModel(onProgress: (GenAiCapabilityState) -> Unit): GenAiCapabilityState =
        withContext(Dispatchers.IO) {
            runCatching {
                generativeModel.download().collect { status ->
                    when (status) {
                        is DownloadStatus.DownloadStarted -> onProgress(
                            GenAiCapabilityState(
                                statusLabel = "Starting Gemini Nano download...",
                                isDownloading = true
                            )
                        )
                        is DownloadStatus.DownloadProgress -> onProgress(
                            GenAiCapabilityState(
                                statusLabel = "Downloading Gemini Nano...",
                                isDownloading = true,
                                downloadProgress = "${status.totalBytesDownloaded / (1024 * 1024)} MB"
                            )
                        )
                        is DownloadStatus.DownloadCompleted -> onProgress(
                            GenAiCapabilityState(
                                statusLabel = "Gemini Nano Ready (On-Device AICore)",
                                isGeminiNanoAvailable = true
                            )
                        )
                        is DownloadStatus.DownloadFailed -> onProgress(
                            GenAiCapabilityState(
                                statusLabel = "Download failed — using Vision AI",
                                isGeminiNanoAvailable = false
                            )
                        )
                    }
                }
            }
            checkCapability()
        }

    /**
     * Generates a natural-language caption + tag list for a captured photo.
     * Returns Triple(caption, tags, sourceLabel).
     */
    suspend fun describePhoto(bitmap: Bitmap): Triple<String, List<String>, String> =
        withContext(Dispatchers.Default) {
            val (labels, ocr) = photoAiProcessor.extractTagsAndOcr(bitmap)

            // Try ML Kit GenAI Image Description first if AICore supports it
            val nanoDescStatus = runCatching { imageDescriber.checkFeatureStatus().await() }.getOrNull()
            if (nanoDescStatus == FeatureStatus.AVAILABLE) {
                val desc = runCatching {
                    val req = ImageDescriptionRequest.builder(bitmap).build()
                    imageDescriber.runInference(req).await().description
                }.getOrNull()
                if (!desc.isNullOrBlank()) {
                    return@withContext Triple(desc, labels, "Gemini Nano ImageDescriber")
                }
            }

            // Try Gemini Nano multimodal Prompt API
            val promptStatus = runCatching { generativeModel.checkStatus() }.getOrNull()
            if (promptStatus == FeatureStatus.AVAILABLE) {
                val promptRes = runCatching {
                    val scaled = downscaleForNano(bitmap)
                    val request = generateContentRequest(
                        ImagePart(scaled),
                        TextPart("Write one concise, vivid caption describing the subject, lighting, and mood of this photo.")
                    ) {
                        maxOutputTokens = 120
                    }
                    val resp = generativeModel.generateContent(request)
                    resp.candidates.firstOrNull()?.text?.trim()
                }.getOrNull()
                if (!promptRes.isNullOrBlank()) {
                    return@withContext Triple(promptRes, labels, "Gemini Nano Multimodal")
                }
            }

            // Fallback: synthesize structured on-device ML Kit vision caption
            val palette = PhotoAiProcessor.computeColorPaletteSummary(bitmap)
            val tagSummary = if (labels.isNotEmpty()) labels.take(3).joinToString(", ") else "Scene"
            val ocrNote = if (ocr.isNotBlank()) " • Contains text (${ocr.lines().firstOrNull()?.take(36) ?: ""})" else ""
            val fallbackCaption = "$tagSummary captured with $palette$ocrNote."
            Triple(fallbackCaption, labels, "On-Device ML Kit Vision")
        }

    /**
     * Answers a user question about the captured photo using Gemini Nano multimodal prompt API,
     * with an intelligent local ML Kit vision fallback when AICore is absent.
     * Returns Pair(answerText, sourceLabel).
     */
    suspend fun askAboutPhoto(bitmap: Bitmap, question: String): Pair<String, String> =
        withContext(Dispatchers.Default) {
            val promptStatus = runCatching { generativeModel.checkStatus() }.getOrNull()
            if (promptStatus == FeatureStatus.AVAILABLE) {
                val nanoAnswer = runCatching {
                    val scaled = downscaleForNano(bitmap)
                    val request = generateContentRequest(
                        ImagePart(scaled),
                        TextPart(question)
                    ) {
                        maxOutputTokens = 280
                    }
                    val resp = generativeModel.generateContent(request)
                    resp.candidates.firstOrNull()?.text?.trim()
                }.getOrNull()
                if (!nanoAnswer.isNullOrBlank()) {
                    return@withContext nanoAnswer to "Gemini Nano (On-Device)"
                }
            }

            // Smart Vision Fallback combining ML Kit Image Labeling + OCR + Color/Tone analysis
            val (labels, ocr) = photoAiProcessor.extractTagsAndOcr(bitmap)
            val palette = PhotoAiProcessor.computeColorPaletteSummary(bitmap)
            val qLower = question.lowercase()

            val answer = buildString {
                when {
                    "text" in qLower || "read" in qLower || "ocr" in qLower || "say" in qLower -> {
                        if (ocr.isNotBlank()) {
                            append("Detected text in photo:\n\"$ocr\"")
                        } else {
                            append("No readable text blocks were detected in this image.")
                        }
                    }
                    "caption" in qLower || "instagram" in qLower || "hashtag" in qLower -> {
                        val lead = labels.firstOrNull() ?: "Moment"
                        val tags = labels.take(4).joinToString(" ") { "#${it.replace(" ", "")}" }
                        append("$lead • $palette\n\n$tags #hkmtech #ShotOnAndroid")
                    }
                    "improve" in qLower || "tip" in qLower || "edit" in qLower -> {
                        append("Lighting & Tone: $palette.\n")
                        append("Detected elements: ${labels.ifEmpty { listOf("General scene") }.joinToString(", ")}.\n")
                        append("Tip: Try 'AI Auto-Enhance' for dynamic range lift or 'AI Bokeh' to separate the main subject.")
                    }
                    else -> {
                        append("On-device vision analysis:\n")
                        append("• Detected subjects: ${labels.ifEmpty { listOf("General scene") }.joinToString(", ")}\n")
                        append("• Lighting & Color: $palette\n")
                        if (ocr.isNotBlank()) {
                            append("• Readable text: \"${ocr.take(140)}\"\n")
                        }
                        append("\n(Note: Full free-form multimodal reasoning activates automatically on Gemini Nano / AICore-supported devices.)")
                    }
                }
            }
            answer to "ML Kit Vision Analyzer"
        }

    private fun downscaleForNano(bitmap: Bitmap, maxDim: Int = 768): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxDim) return bitmap
        val scale = maxDim.toFloat() / longest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true
        )
    }

    fun close() {
        runCatching { generativeModel.close() }
        runCatching { imageDescriber.close() }
    }
}
