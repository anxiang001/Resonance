package app.resonance

object Lyrics {
    private val karaoke=Regex("""^\[(\d+),(\d+)](.*)$""")
    private val syllable=Regex("""\((\d+),(\d+)(?:,\d+)?\)""")
    private val stamp=Regex("""\[(\d+:[0-5]?\d(?:[.:,]\d+)?)\]""")
    private val word=Regex("""<(\d+:[0-5]?\d(?:[.:,]\d+)?)>""")
    private val srt=Regex("""(?m)^(\d+:\d+:\d+[,.]\d+)\s*-->\s*(\d+:\d+:\d+[,.]\d+)[^\n]*\n([\s\S]*?)(?=\n\s*\n|\z)""")
    private fun lrcTime(tag:String)=time(if(tag.count{it==':'}==2) tag.substringBeforeLast(':')+"."+tag.substringAfterLast(':') else tag)
    private fun time(x:String):Long {
        if(x.endsWith("ms")) return x.dropLast(2).toLongOrNull()?:0
        if(x.endsWith("s")) return ((x.dropLast(1).toDoubleOrNull()?:0.0)*1000).toLong()
        return (x.replace(',','.').split(':').fold(0.0) { total,n->total*60+(n.toDoubleOrNull()?:0.0) }*1000+.5).toLong()
    }
    fun parse(raw:String):List<Line> {
        val data=raw.trim().removePrefix("\uFEFF").replace("\r\n","\n").replace('\r','\n')
            .replace('\u0000','\n').replace("\\r\\n","\n").replace("\\n","\n")
        if(data.isBlank()) return emptyList()
        if("-->" in data && srt.containsMatchIn(data)) return pairLines(srt.findAll(data).map {
            val (a,b,text)=it.destructured
            Line(time(a),text.replace(Regex("<br\\s*/?>"),"\n").replace(Regex("<[^>]+>"),""),end=time(b))
        }.sortedBy { it.time }.toList())
        if(data.contains("<tt")) return pairLines(ttml(data))
        val shift=Regex("""\[offset:([+-]?\d+)]""",RegexOption.IGNORE_CASE).find(data)?.groupValues?.get(1)?.toLongOrNull()?:0
        val entries=mutableListOf<Line>()
        for(row in data.lines()) {
            val timed=karaoke.matchEntire(row.trim())
            if(timed!=null){
                val start=timed.groupValues[1].toLongOrNull()?:continue
                val duration=timed.groupValues[2].toLongOrNull()?:continue
                val rawLine=timed.groupValues[3]
                val marks=syllable.findAll(rawLine).toList()
                val words=mutableListOf<Word>()
                val clean=StringBuilder()
                var pos=0
                val prefix=marks.firstOrNull()?.range?.first==0
                marks.forEach { m->
                    val before=clean.length
                    clean.append(rawLine.substring(pos,m.range.first))
                    words+=Word((m.groupValues[1].toLongOrNull()?:start)+shift,if(prefix) clean.length else before)
                    pos=m.range.last+1
                }
                clean.append(rawLine.substring(pos))
                if(clean.isNotBlank())entries+=Line((start+shift).coerceAtLeast(0),clean.toString(),words=words,end=start+duration+shift)
                continue
            }
            val tags=stamp.findAll(row).toList()
            if(tags.isEmpty()) {
                val prior=entries.lastOrNull()
                val next=row.trim()
                if(prior!=null && english(prior.text) && prior.translation.isBlank() &&
                    chinese(next) && !next.startsWith("[") && !next.startsWith("{"))
                    entries[entries.lastIndex]=prior.copy(translation=next)
                continue
            }
            val body=stamp.replace(row,"").trim()
            val words=mutableListOf<Word>()
            val text=StringBuilder()
            var i=0
            for(m in word.findAll(body)) {
                text.append(body.substring(i,m.range.first))
                words.add(Word(lrcTime(m.groupValues[1])+shift,text.length))
                i=m.range.last+1
            }
            text.append(body.substring(i))
            for(tag in tags) {
                val ts=tag.groupValues[1]
                val millis=lrcTime(ts)
                val delta=millis-lrcTime(tags.first().groupValues[1])
                if(text.isNotBlank()) entries+=Line((millis+shift).coerceAtLeast(0),text.toString(),words=words.map{it.copy(time=it.time+delta)})
            }
        }
        if(entries.isEmpty())return pairLines(data.lines()
            .filter{it.isNotBlank() && !it.trim().matches(Regex("""\[[a-zA-Z]+:.*]"""))}
            .map{Line(-1,it.trim())})
        return pairLines(entries)
    }
    // Only timed paragraphs and text spans. Never resolve external XML entities.
    private fun ttml(src:String):List<Line> {
        val p=Regex("""<(?:\w+:)?p\b([^>]*)>(.*?)</(?:\w+:)?p>""",RegexOption.DOT_MATCHES_ALL)
        val attrs=Regex("""(begin|end)=["']([^"']+)["']""")
        val span=Regex("""<(?:\w+:)?span\b([^>]*)>(.*?)</(?:\w+:)?span>""",RegexOption.DOT_MATCHES_ALL)
        fun clean(s:String)=s.replace(Regex("<[^>]+>"),"").replace("&amp;","&").replace("&lt;","<").replace("&gt;",">")
        fun fields(s:String)=attrs.findAll(s).associate { it.groupValues[1] to time(it.groupValues[2]) }
        return p.findAll(src).mapNotNull {
            val (a,body)=it.destructured
            val at=fields(a)
            val words=mutableListOf<Word>()
            val text=StringBuilder()
            var pos=0
            for(m in span.findAll(body)) {
                text.append(clean(body.substring(pos,m.range.first)))
                fields(m.groupValues[1])["begin"]?.let { t-> words+=Word(t,text.length) }
                text.append(clean(m.groupValues[2]))
                pos=m.range.last+1
            }
            text.append(clean(body.substring(pos)))
            val begin=at["begin"]?:words.firstOrNull()?.time?:return@mapNotNull null
            Line(begin,text.toString(),words=words,end=at["end"])
        }.sortedBy { it.time }.toList()
    }
}

/** Prefer multiple distinct cue points. A single tagged title cannot drive scrolling.
 * Equal rank keeps input order, so a user's timed edit wins over another track. */
internal fun preferredLyrics(sources:Iterable<String>):String {
    var best=""
    var quality=0
    for(source in sources){
        if(source.isBlank())continue
        val lines=Lyrics.parse(source)
        if(lines.isEmpty())continue
        val score=when {
            lines.first().time<0 -> 1
            lines.last().time>lines.first().time -> 3
            else -> 2
        }
        if(score>quality){quality=score;best=source}
        if(quality==3)break
    }
    return best
}
