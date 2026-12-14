package app.resonance

import org.junit.Assert.*
import org.junit.Test

class LyricsTest {
    @Test fun enhanced() {
        val lines=Lyrics.parse("[offset:100]\n[00:02.00]<00:02.00>Hello <00:03.10>world\n[00:02.00]你好\n[00:05.00][01:00.00]Again")
        assertEquals(3,lines.size)
        assertEquals("你好",lines[0].translation)
        assertEquals("Hello world",lines[0].text)
        assertEquals(Word(3200,6),lines[0].words[1])
        assertTrue(lines[1].words.isEmpty())
        assertEquals(-1,activeIndex(lines,2099))
        assertEquals(0,activeIndex(lines,2100))
        assertEquals(2,activeIndex(lines,60100))
    }
    @Test fun subtitles() {
        val srt=Lyrics.parse("1\r\n00:01:05,001 --> 00:01:06,002\r\nA\r\n\r\n2\n00:02:03,004 --> 00:02:04,005\nB")
        assertEquals(2,srt.size);assertEquals(65001L,srt[0].time);assertEquals(66002L,srt[0].end)
        val xml=Lyrics.parse("""<tt><p begin="1.5s" end="2s"><span begin="1500ms">Hey</span></p></tt>""")
        assertEquals(Word(1500,0),xml.single().words.single())
        assertEquals(-1L,Lyrics.parse("没有时间戳").single().time)
    }
    @Test fun display() {
        assertEquals("02:18",clock(138400))
        assertEquals("00:00",clock(-1))
        assertEquals("LOSSLESS",Song("a","b","c",42,codec="audio/flac").quality)
        assertFalse(Song("a.flac","b","c",42,codec="audio/mpeg").lossless)
    }
}