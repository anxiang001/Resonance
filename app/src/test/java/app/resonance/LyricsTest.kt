package app.resonance

import org.junit.Assert.*
import org.junit.Test

class LyricsTest {
    @Test fun localTranslationsStartVisibleAndCanBeHidden() {
        val state=Bilingual(Lyrics.parse("[00:01.00]Hello\n[00:01.00]你好\n[00:02.00]Bye"))
        assertTrue(state.visible)
        state.tap()
        assertFalse(state.visible)
        state.tap()
        assertTrue(state.visible)
        assertFalse(state.choose)
    }
    @Test fun noAutomaticMachineTranslation() {
        assertFalse(Bilingual(emptyList()).visible)
        val state=Bilingual(listOf(Line(1000,"Hello")))
        assertFalse(state.visible || state.choose || state.working)
        state.tap()
        assertTrue(state.choose)
        assertFalse(state.working)
    }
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
    @Test fun enhancedRepeatAndSeek() {
        val lines=Lyrics.parse("[00:02:01][01:12,010]<00:02.010>A<00:02.51>B")
        assertEquals(listOf(2010L,72010L),lines.map{it.time})
        assertEquals(listOf(Word(72010L,0),Word(72510L,1)),lines.last().words)
        assertEquals(1,activeIndex(lines,72010))
        assertEquals(0,activeIndex(lines,72009))
        assertEquals(-1,activeIndex(lines,0))
    }
    @Test fun karaokeAndPlainText() {
        for(data in listOf("[1200,900](1200,450,0)春(1650,450,0)天","[1200,900]春(1200,450)天(1650,450)")){
            val line=Lyrics.parse(data).single()
            assertEquals("春天",line.text)
            assertEquals(listOf(Word(1200,0),Word(1650,1)),line.words)
            assertEquals(2100L,line.end)
        }
        val plain=Lyrics.parse("[ar:example]\n云\n雨\n风")
        assertEquals(listOf(-1L,-1L,-1L),plain.map{it.time})
    }
    @Test fun englishOriginalAndChineseTranslationUseOneClock() {
        val rows=Lyrics.parse("[00:01.00]你好\n[00:01.00]<00:01.00>Hello\n[00:04.00]Blue sky\n[00:04.12]蓝天\n[00:09]Daylight\n天亮了")
        assertEquals(listOf("Hello","Blue sky","Daylight"),rows.map{it.text})
        assertEquals(listOf("你好","蓝天","天亮了"),rows.map{it.translation})
        assertEquals(Word(1000,0),rows.first().words.single())
        assertEquals(1,activeIndex(rows,4120))
        assertEquals(1,activeIndex(rows,8999))
    }
    @Test fun bilingualTextAndSubtitles() {
        val plain=Lyrics.parse("Sunlight\n阳光\nRiver\n河流")
        assertEquals(listOf("Sunlight","River"),plain.map{it.text})
        assertTrue(plain.all{it.time==-1L})
        val sub=Lyrics.parse("1\n00:00:02,300 --> 00:00:05,000\nMorning\n早晨")
        assertEquals("早晨",sub.single().translation)
        assertEquals("Morning",sub.single().text)
        assertEquals("清风",Lyrics.parse("[00:01.01]Wind（清风）").single().translation)
        assertEquals(3,Lyrics.parse("[00:02]Hello\n[00:08]今夜月亮很美\n[00:12]心事很轻").size)
    }
    @Test fun oneModeAtATime() {
        assertEquals(PlayMode.RANDOM,PlayMode.LOOP.next())
        assertEquals(PlayMode.SINGLE,PlayMode.RANDOM.next())
        assertEquals(PlayMode.LOOP,PlayMode.SINGLE.next())
        for(m in PlayMode.entries)assertEquals(m,PlayMode.from(m.random,m.repeat))
    }
    @Test fun addingSubfolderDoesNotUnhideSiblings() {
        val hidden=setOf("primary:Music/","primary:Music/Live/Skip/")
        val restored=setOf("primary:Music/Live/")
        assertTrue(folderIsHidden("primary:Music/Other/",hidden,restored))
        assertFalse(folderIsHidden("primary:Music/Live/2020/",hidden,restored))
        assertTrue(folderIsHidden("primary:Music/Live/Skip/",hidden,restored))
        assertFalse(folderIsHidden("primary:Musical/",hidden,restored))
        assertFalse(folderIsHidden("sdcard:Music/Other/",hidden,restored))
    }

    @Test fun oldPlainCacheCannotMaskEmbeddedTimecodes() {
        val plain="First\nSecond"
        val synced="[00:01.00]First\n[00:04.00]Second"
        assertEquals(synced,preferredLyrics(listOf(synced,plain)))
        assertEquals(synced,preferredLyrics(listOf(plain,"[00:00.00]Title",synced)))
        val edit="[00:02]First\n[00:05]Second"
        assertEquals(edit,preferredLyrics(listOf(edit,plain,synced)))
        assertEquals(plain,preferredLyrics(listOf("",plain)))
    }
    @Test fun realWorldTagSeparators() {
        for(separator in listOf("\r","\r\n","\\n","\\r\\n","\u0000")){
            val lines=Lyrics.parse("[00:00]First"+separator+"[00:03]Second")
            assertEquals(listOf("First","Second"),lines.map{it.text})
            assertEquals(1,activeIndex(lines,3000))
        }
    }
    @Test fun sidecarNeverMovesOriginalCues(){
        val original=Lyrics.parse("[00:19.282]First\n[00:23.769]Second")
        val joined=withTranslation(original,Lyrics.parse("[00:19.301]第一句\n[00:20.5]空\n[00:23.769]第二句"))
        assertEquals(listOf(19282L,23769L),joined.map{it.time})
        assertEquals(listOf("第一句","第二句"),joined.map{it.translation})
        assertEquals(0,activeIndex(joined,23768))
        assertEquals(1,activeIndex(joined,23769))
    }
    @Test fun alignmentSurvivesPreferenceRoundTrip(){
        assertEquals(LyricAlignment.LEFT,LyricAlignment.from(null))
        assertEquals(LyricAlignment.LEFT,LyricAlignment.from(99))
        assertEquals(LyricAlignment.LEFT,LyricAlignment.from(-1))
        LyricAlignment.entries.forEachIndexed { i, option->
            assertEquals(option,LyricAlignment.from(option.ordinal))
            assertEquals(i/2f,option.anchor,0f)
        }
    }
    @Test fun fontSizeRange(){
        assertEquals(10f..60f,lyricSizeRange)
        assertEquals(36,lyricFontSize(null))
        for(i in 10..60)assertEquals(i,lyricFontSize(i))
        assertEquals(10,lyricFontSize(1))
        assertEquals(60,lyricFontSize(99))
    }
    @Test fun display() {
        assertEquals("02:18",clock(138400))
        assertEquals("00:00",clock(-1))
        assertEquals("LOSSLESS",Song("a","b","c",42,codec="audio/flac").quality)
        assertFalse(Song("a.flac","b","c",42,codec="audio/mpeg").lossless)
    }
}
