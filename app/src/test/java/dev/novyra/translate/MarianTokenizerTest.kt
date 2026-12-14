package dev.novyra.translate

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Small synthetic vocabulary, so the expected ids can be worked out by hand:
 * 0 </s>, 1 <unk>, 2 <pad>, 3 "▁", 4 "▁a", 5 "b", 6 "a".
 */
class MarianTokenizerTest {
    private val json = """
        {
          "model": {
            "type": "Unigram",
            "vocab": [
              ["</s>", 0.0], ["<unk>", 0.0], ["<pad>", 0.0],
              ["\u2581", -2.0], ["\u2581a", -1.0], ["b", -1.0], ["a", -3.0]
            ]
          }
        }
    """.trimIndent()

    private val tokenizer = MarianTokenizer(json)

    @Test fun encodesWithTheBestSegmentation() {
        // "ab" -> "▁a" + "b" (score -2) beats "▁" + "a" + "b" (score -6)
        assertArrayEquals(intArrayOf(4, 5, 0), tokenizer.encode("ab"))
    }

    @Test fun decodeDropsSpecialTokensAndRestoresSpaces() {
        assertEquals("ab", tokenizer.decode(intArrayOf(4, 5, 0)))
        assertEquals("ab", tokenizer.decode(intArrayOf(3, 4, 5, 0)))
    }

    @Test fun unknownCharactersMapToUnk() {
        // "z" is not in the vocabulary, so it becomes <unk> (id 1)
        assertArrayEquals(intArrayOf(3, 1, 0), tokenizer.encode("z"))
    }

    @Test fun collapsesWhitespace() {
        assertArrayEquals(tokenizer.encode("ab"), tokenizer.encode("  ab \n"))
    }

    @Test fun rejectsOtherTokenizerTypes() {
        val bpe = """{"model": {"type": "BPE", "vocab": []}}"""
        assertThrows(IllegalArgumentException::class.java) { MarianTokenizer(bpe) }
    }

    @Test fun emptyTextEncodesToEndOfSentenceOnly() {
        assertArrayEquals(intArrayOf(0), tokenizer.encode(""))
    }
}
