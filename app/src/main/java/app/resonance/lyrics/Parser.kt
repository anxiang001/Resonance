package app.resonance

object Lyrics {
    private val stamp=Regex("""\[(\d+:[0-5]?\d(?:[.:]\d+)?)\]""")
    private val word=Regex("""<(\d+:[0-5]?\d(?:[.:]\d+)?)>""")
    private val srt=Regex("""(?m)^(\d+:\d+:\d+[,.]\d+)\s*-->\s*(\d+:\d+:\d+[,.]\d+)[^\n]*\n([\s\S]*?)(?=\n\s*\n|$)""")
    private fun time(x:String):Long {
        if(x.endsWith("ms")) return x.dropLast(2).toLongOrNull()?:0
        if(x.endsWith("s")) return ((x.dropLast(1).toDoubleOrNull()?:0.0)*1000).toLong()
        return (x.replace(',','.').split(':').fold(0.0) { total,n->total*60+(n.toDoubleOrNull()?:0.0) }*1000+.5).toLong()
    }
    fun parse(raw:String):List<Line> {
        val data=raw.trim().removePrefix("\uFEFF").replace("\r","")
        if(data.isBlank()) return emptyList()
        if("-->" in data) return srt.findAll(data).map {
            val (a,b,text)=it.destructured
            Line(time(a),text.replace(Regex("<[^>]+>"),""),end=time(b))
        }.sortedBy { it.time }.toList()
        if(data.contains("<tt")) return ttml(data)
        val shift=Regex("""\[offset:([+-]?\d+)]""",RegexOption.IGNORE_CASE).find(data)?.groupValues?.get(1)?.toLongOrNull()?:0
        val entries=mutableListOf<Line>()
        for(row in data.lines()) {
            val tags=stamp.findAll(row).toList()
            if(tags.isEmpty()) continue
            val body=stamp.replace(row,"").trim()
            val words=mutableListOf<Word>()
            val text=StringBuilder()
            var i=0
            for(m in word.findAll(body)) {
                text.append(body.substring(i,m.range.first))
                words.add(Word(time(m.groupValues[1])+shift,text.length))
                i=m.range.last+1
            }
            text.append(body.substring(i))
            for(tag in tags) {
                val ts=tag.groupValues[1]
                val millis=time(if(ts.count { it==':' }==2) ts.substringBeforeLast(':')+"."+ts.substringAfterLast(':') else ts)
                if(text.isNotBlank()) entries+=Line((millis+shift).coerceAtLeast(0),text.toString(),words=words)
            }
        }
        if(entries.isEmpty()) return data.lines().filter { it.isNotBlank() }.map { Line(-1,it) }
        return entries.groupBy { it.time }.toSortedMap().map { (_,same)->
            same.first().copy(translation=same.drop(1).joinToString("\n"){it.text})
        }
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
