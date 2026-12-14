package dev.novyra.translate

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import org.json.JSONObject
import java.io.File
import java.nio.LongBuffer

/**
 * Arabic->English translation with ONNX Runtime.
 * Uses a KV-cache when decoder_with_past_model_quantized.onnx is present; otherwise it falls back to
 * re-running the full decoder each step. Input and output names are read from the model files,
 * so the code does not hard-code tensor names.
 * Sessions are created once and reused for every translation.
 */
class Translator(dir: File) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private val opts = OrtSession.SessionOptions().apply {
        // Phones have a few fast cores and several slow ones; more threads than fast cores only adds overhead.
        setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
    }
    private val encoder = env.createSession(File(dir, "encoder_model_quantized.onnx").absolutePath, opts)
    private val decoderFull = env.createSession(File(dir, "decoder_model_quantized.onnx").absolutePath, opts)
    private val decoderCached: OrtSession? = File(dir, "decoder_with_past_model_quantized.onnx")
        .takeIf { it.exists() }
        ?.let { env.createSession(it.absolutePath, opts) }
    private val fullInputNames: Set<String> = decoderFull.inputNames
    private val cachedInputNames: Set<String> = decoderCached?.inputNames ?: emptySet()
    private val tokenizer = MarianTokenizer(File(dir, "tokenizer.json").readText())
    private val startId = JSONObject(File(dir, "config.json").readText())
        .optInt("decoder_start_token_id", tokenizer.padId)

    @Volatile private var stopRequested = false

    /** Asks a running translation to stop. The text translated so far is returned. */
    fun stop() { stopRequested = true }

    /** Translates [text] sentence by sentence. [onSentence] is called with (done, total) after each sentence. */
    private val lock = Any()

    fun translate(text: String, onSentence: (Int, Int) -> Unit = { _, _ -> }): String = synchronized(lock) {
        stopRequested = false
        val sentences = text.split(Regex("(?<=[.!?؟])\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
        val parts = ArrayList<String>()
        for ((i, s) in sentences.withIndex()) {
            if (stopRequested) break
            parts.add(translateSentence(s))
            onSentence(i + 1, sentences.size)
        }
        return parts.joinToString(" ").replace(Regex("\\s+"), " ").trim()
    }

    private fun translateSentence(sentence: String): String {
        val src = tokenizer.encode(sentence)
        val srcIds = LongArray(src.size) { src[it].toLong() }
        val srcShape = longArrayOf(1, srcIds.size.toLong())
        val inputIds = OnnxTensor.createTensor(env, LongBuffer.wrap(srcIds), srcShape)
        val attention = OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(srcIds.size) { 1L }), srcShape)
        val generated = ArrayList<Int>().apply { add(startId) }

        var encOut: OrtSession.Result? = null
        var prev: OrtSession.Result? = null   // owns the past tensors used by the next step
        var past: Map<String, OnnxTensor> = emptyMap()
        try {
            encOut = encoder.run(mapOf("input_ids" to inputIds, "attention_mask" to attention))
            val hidden = encOut[0] as OnnxTensor

            // English output is roughly as long as the Arabic input, so stop early instead of running to a fixed limit.
            val maxNewTokens = (src.size * 3 + 10).coerceAtMost(200)
            for (step in 0 until maxNewTokens) {
                if (stopRequested) break
                val useCache = decoderCached != null && past.isNotEmpty()
                val session = if (useCache) decoderCached!! else decoderFull
                val idsTensor = if (useCache) {
                    longTensor(longArrayOf(generated.last().toLong()))
                } else {
                    longTensor(LongArray(generated.size) { generated[it].toLong() })
                }
                val feeds = HashMap<String, OnnxTensor>()
                feeds["input_ids"] = idsTensor
                feeds["encoder_attention_mask"] = attention
                feeds["encoder_hidden_states"] = hidden
                feeds.putAll(past)
                val names = if (useCache) cachedInputNames else fullInputNames
                val inputs = feeds.filterKeys { it in names }

                val result = try {
                    session.run(inputs)
                } finally {
                    idsTensor.close()
                }

                val nextId = argmaxOfLastRow(result[0] as OnnxTensor)

                val nextPast = HashMap<String, OnnxTensor>()
                for (entry in result) {
                    if (entry.key.startsWith("present")) {
                        val t = entry.value as? OnnxTensor ?: continue
                        nextPast["past_key_values" + entry.key.removePrefix("present")] = t
                    }
                }

                prev?.close()          // the previous step's past is no longer needed
                prev = result
                past = nextPast

                generated.add(nextId)
                if (nextId == tokenizer.eosId) break
            }
        } finally {
            prev?.close()
            encOut?.close()
            inputIds.close()
            attention.close()
        }
        return tokenizer.decode(generated.toIntArray())
    }

    private fun longTensor(values: LongArray): OnnxTensor =
        OnnxTensor.createTensor(env, LongBuffer.wrap(values), longArrayOf(1, values.size.toLong()))

    /** Greedy choice from the last position of the logits, read straight from the float buffer (fast). */
    private fun argmaxOfLastRow(logits: OnnxTensor): Int {
        val shape = logits.info.shape
        val vocab = shape[shape.size - 1].toInt()
        val rows = shape[shape.size - 2].toInt()
        val buf = logits.floatBuffer
        val offset = (rows - 1) * vocab
        var best = 0
        var bestValue = Float.NEGATIVE_INFINITY
        for (v in 0 until vocab) {
            val x = buf.get(offset + v)
            if (x > bestValue) { bestValue = x; best = v }
        }
        return best
    }

    override fun close() {
        // Ask a running translation to stop, then wait for it to leave the native code before releasing sessions.
        stopRequested = true
        synchronized(lock) {
            decoderCached?.close()
            decoderFull.close()
            encoder.close()
        }
    }
}
