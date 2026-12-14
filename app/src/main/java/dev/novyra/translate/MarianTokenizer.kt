package dev.novyra.translate

import org.json.JSONObject
import java.text.Normalizer

/**
 * SentencePiece Unigram tokenizer read from a Hugging Face tokenizer.json.
 * Only what translation needs: encode text to ids and decode ids back to text.
 */
class MarianTokenizer(json: String) {
    private val pieces = ArrayList<String>()
    private val scores = ArrayList<Double>()
    private val pieceToId = HashMap<String, Int>()
    private val maxPieceLen: Int
    private val unkId: Int
    val eosId: Int
    val padId: Int

    init {
        val model = JSONObject(json).getJSONObject("model")
        require(model.optString("type") == "Unigram") { "Unsupported tokenizer type: ${model.optString("type")}" }
        val vocab = model.getJSONArray("vocab")
        var longest = 1
        for (i in 0 until vocab.length()) {
            val entry = vocab.getJSONArray(i)
            val piece = entry.getString(0)
            pieces.add(piece)
            scores.add(entry.getDouble(1))
            pieceToId.putIfAbsent(piece, i)
            if (piece.length > longest) longest = piece.length
        }
        maxPieceLen = longest
        unkId = model.optInt("unk_id", pieceToId["<unk>"] ?: 2)
        eosId = pieceToId["</s>"] ?: 0
        padId = pieceToId["<pad>"] ?: 59513
    }

    /** Text -> token ids, with the end-of-sentence id appended. */
    fun encode(text: String): IntArray {
        val normalized = Normalizer.normalize(text.trim(), Normalizer.Form.NFKC).replace(Regex("\\s+"), " ")
        if (normalized.isEmpty()) return intArrayOf(eosId)
        val s = "\u2581" + normalized.replace(' ', '\u2581')
        val n = s.length
        val best = DoubleArray(n + 1) { Double.NEGATIVE_INFINITY }
        val back = IntArray(n + 1)
        val backId = IntArray(n + 1)
        best[0] = 0.0
        for (i in 0 until n) {
            if (best[i] == Double.NEGATIVE_INFINITY) continue
            var matched = false
            val maxJ = minOf(n, i + maxPieceLen)
            for (j in i + 1..maxJ) {
                val id = pieceToId[s.substring(i, j)] ?: continue
                matched = true
                val score = best[i] + scores[id]
                if (score > best[j]) { best[j] = score; back[j] = i; backId[j] = id }
            }
            if (!matched) {
                val score = best[i] - 100.0
                if (score > best[i + 1]) { best[i + 1] = score; back[i + 1] = i; backId[i + 1] = unkId }
            }
        }
        val out = ArrayList<Int>()
        var pos = n
        while (pos > 0) {
            out.add(backId[pos])
            pos = back[pos]
        }
        out.reverse()
        out.add(eosId)
        return out.toIntArray()
    }

    /** Token ids -> text. Special tokens are dropped. */
    fun decode(ids: IntArray): String =
        ids.filter { it != padId && it != eosId && it in pieces.indices }
            .joinToString("") { pieces[it] }
            .replace('\u2581', ' ')
            .trim()
}
