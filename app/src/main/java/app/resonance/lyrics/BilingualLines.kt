package app.resonance

private val latin=Regex("[A-Za-z]")
private val han=Regex("[\\u3400-\\u9fff]")
private val kana=Regex("[\\u3040-\\u30ff\\uac00-\\ud7af]")
private val divider=Regex("""\s*(?:\r?\n|\\[nN]|//+|[|｜]| / |<br\s*/?>)\s*""",RegexOption.IGNORE_CASE)
private val bracketed=Regex("""^(.+?[A-Za-z].*?)\s*[(（【]([^()（）【】]+)[)）】]\s*$""")
private val translationTag=Regex("""^(?:译文|翻译|中文|翻译歌词|zh(?:-cn)?)\s*[:：]\s*""",RegexOption.IGNORE_CASE)
internal fun english(text:String)=latin.containsMatchIn(text) && !han.containsMatchIn(text) && !kana.containsMatchIn(text)
internal fun chinese(text:String)=han.containsMatchIn(text) && !kana.containsMatchIn(text) &&
    han.findAll(text).count()*2>=latin.findAll(text).count()

private fun Line.paired(other:String):Line {
    val sub=other.trim().replaceFirst(translationTag,"")
    if(sub.isBlank() || sub==text || sub in translation.lines())return this
    return copy(translation=if(translation.isBlank())sub else translation+"\n"+sub)
}
private fun Line.splitInline():Line {
    if(!han.containsMatchIn(text) || !latin.containsMatchIn(text))return this
    val pieces=bracketed.matchEntire(text)?.groupValues?.drop(1)?:divider.split(text)
    if(pieces.size!=2)return this
    val en=pieces.firstOrNull(::english)?.trim()?:return this
    val zh=pieces.firstOrNull(::chinese)?:return this
    return copy(text=en,words=if(text.startsWith(en))words.filter{it.start<en.length} else emptyList()).paired(zh)
}

// A translation shares its original's clock. Keep word timings from the original,
// even when a bilingual file stores its Chinese track before the English track.
internal fun pairLines(raw:List<Line>):List<Line> {
    if(raw.isEmpty())return raw
    val timed=raw.first().time>=0
    val split=raw.map {it.splitInline()}
    val rows=if(!timed)split else split.groupBy{it.time}.toSortedMap().values.map {same->
        if(same.size==1)return@map same.first()
        val main=if(same.any {chinese(it.text)})same.firstOrNull{english(it.text)}?:same.first() else same.first()
        same.fold(main){line,next->line.paired(next.text).paired(next.translation)}
    }
    val candidates=rows.indices.filter { i->
        i>0 && chinese(rows[i].text) && english(rows[i-1].text) && rows[i-1].translation.isBlank() && rows[i].words.isEmpty()
    }
    // For untagged text require repeated English/Chinese pairs. Do not discard
    // an isolated Chinese verse just because the previous line was in English.
    val alternating=candidates.size>=2 && candidates.size*5>=rows.size*2
    val out=ArrayList<Line>(rows.size)
    for((i,row) in rows.withIndex()){
        val prev=out.lastOrNull()
        if(prev!=null && row.words.isEmpty() && row.translation.isBlank()){
            val delta=row.time-prev.time
            val linked=translationTag.containsMatchIn(row.text) || (timed && delta in 0..350) ||
                (alternating && (!timed || delta in 0..1500))
            if(linked && english(prev.text) && chinese(row.text) && prev.translation.isBlank()){
                out[out.lastIndex]=prev.paired(row.text)
                continue
            }
            if(timed && delta in 0..250 && english(row.text) && chinese(prev.text) && prev.words.isEmpty() && prev.translation.isBlank()){
                out[out.lastIndex]=row.paired(prev.text)
                continue
            }
        }
        out.add(row)
    }
    return out
}

// A separate translated LRC never adds cue points or changes the playback order.
internal fun withTranslation(original:List<Line>,translated:List<Line>):List<Line>{
    if(original.isEmpty() || translated.isEmpty())return original
    val timed=original.first().time>=0 && translated.first().time>=0
    return original.mapIndexed { i,line->
        if(line.translation.isNotBlank() || !english(line.text))return@mapIndexed line
        val match=if(timed){
            val pos=activeIndex(translated,line.time)
            listOfNotNull(translated.getOrNull(pos),translated.getOrNull(pos+1))
                .minByOrNull { kotlin.math.abs(it.time-line.time) }
                ?.takeIf { kotlin.math.abs(it.time-line.time)<=400 }
        } else if(original.size==translated.size)translated[i] else null
        if(match!=null && chinese(match.text))line.paired(match.text) else line
    }
}
