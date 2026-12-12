package id.harness.hcbridge

import id.harness.hcbridge.logic.SleepStages
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

object Details {
 fun number(v:JSONObject,vararg names:String)=names.firstNotNullOfOrNull { k ->
   v.optDouble(k,Double.NaN).takeIf { it.isFinite() && it>=0 }
 }
 fun stress(v:JSONObject)=number(v,"avg_stress","stress_avg","avg_pressure","stress","stress_value")?.takeIf{it in 1.0..100.0}
 fun pressureSummary(daily:Double?,recent:Double?,at:String,missing:String):String {
  val lines=mutableListOf<String>()
  if(daily!=null)lines.add("$daily（日汇总）")
  if(recent!=null)lines.add("$recent（最近采样 $at）")
  return if(lines.isEmpty())missing else lines.joinToString("\n压力值  ")
 }
 fun shortText(day:String,stress:String,stamp:String):String {
  if(stress.firstOrNull()?.isDigit()!=true)return ""
  val checked=if(stamp.isNotBlank() && !stress.contains("补录"))"\n应用查询时间  $stamp" else ""
  return "小米运动健康  $day\n压力值  $stress$checked"
 }
 fun calories(v:JSONObject)=number(v,"calories")?.takeIf{it<=100000}
 fun mainSleep(days:List<JSONObject>,now:Long):Triple<Long,Long,JSONObject>? {
  for(day in days.asReversed()){
   val rows=day.optJSONArray("segment_details") ?: continue
   val seg=(0 until rows.length()).mapNotNull{rows.optJSONObject(it)}
    .filter{Policy.span(it.optLong("bedtime"),it.optLong("wake_up_time"),now)}
    .maxByOrNull{it.optLong("wake_up_time")-it.optLong("bedtime")} ?: continue
   val v=JSONObject(seg.toString())
   if(seg.has("duration"))v.put("total_duration",seg.optInt("duration"))
   if(rows.length()==1){
    for(k in listOf("sleep_rem_duration","sleep_deep_duration","sleep_light_duration","total_duration","sleep_score","sleep_awake_duration","awake_count"))
     if(!day.isNull(k))v.put(k,day.opt(k))
   }
   return Triple(seg.optLong("bedtime"),seg.optLong("wake_up_time"),v)
  }
  return null
 }
 fun normalized(v:JSONObject,b:Long,e:Long):JSONObject {
  val parts=SleepStages.fromXiaomiItems(v.optJSONArray("items"),b,e)
  val complete=parts.isNotEmpty() && parts.first().start==b && parts.last().end==e &&
    parts.zipWithNext().all{it.first.end==it.second.start} && parts.none{it.type==0}
  fun mins(key:String,type:Int):Int?=number(v,key)?.roundToInt() ?:
    if(complete)(parts.filter{it.type==type}.sumOf{it.end-it.start}/60.0).roundToInt() else null
  val awake=mins("sleep_awake_duration",1)
  val count=number(v,"awake_count")?.toInt() ?: if(complete)parts.count{it.type==1} else null
  val total=number(v,"total_duration","sleep_duration")?.toInt() ?: awake?.let{((e-b)/60).toInt()-it}
  val stages=listOf(mins("sleep_rem_duration",6),mins("sleep_light_duration",4),mins("sleep_deep_duration",5))
  val valid=total!=null && total>0 && stages.all{it!=null} && kotlin.math.abs(stages.filterNotNull().sum()-total)<=1
  val o=JSONObject().put("begin",b).put("end",e)
  fun put(k:String,x:Int?){if(x!=null && x>=0)o.put(k,x)}
  put("minutes",total?.takeIf{it>0});put("awake",awake);put("count",count)
  if(valid){put("rem",stages[0]);put("light",stages[1]);put("deep",stages[2])}
  put("score",number(v,"sleep_score")?.toInt())
  if(parts.isNotEmpty())o.put("segments",org.json.JSONArray().apply{parts.forEach{put(org.json.JSONArray().put(it.start).put(it.end).put(it.type))}})
  return o
 }
 fun sleep(v:JSONObject,b:Long,e:Long):String {
  val parts=SleepStages.fromXiaomiItems(v.optJSONArray("items"),b,e)
  val complete=parts.isNotEmpty() && parts.first().start==b && parts.last().end==e &&
    parts.zipWithNext().all{it.first.end==it.second.start} && parts.none{it.type==0}
  fun mins(key:String,type:Int):Int?=number(v,key)?.roundToInt() ?:
    if(complete)(parts.filter{it.type==type}.sumOf{it.end-it.start}/60.0).roundToInt() else null
  val awake=mins("sleep_awake_duration",1)
  val count=number(v,"awake_count")?.toInt() ?: if(complete)parts.count{it.type==1} else null
  val total=number(v,"total_duration","sleep_duration")?.toInt() ?: awake?.let{((e-b)/60).toInt()-it}
  val stages=listOf(mins("sleep_rem_duration",6),mins("sleep_light_duration",4),mins("sleep_deep_duration",5))
  val valid=total!=null && total>0 && stages.all{it!=null} && kotlin.math.abs(stages.filterNotNull().sum()-total)<=1
  return buildString{
   append("入睡 "+whenAt(b)+"\n醒来 "+whenAt(e)+"\n")
   append("睡眠时长 "+(total?.takeIf{it>0}?.let{"${it/60}小时${it%60}分"}?:"暂无数据")+"\n")
   append("清醒 "+(count?.let{"${it}次"}?:"次数未知")+" · "+(awake?.let{"${it}分钟"}?:"时长未知"))
   stages.forEachIndexed{i,m->
    append("\n"+listOf("快速眼动","浅睡","深睡")[i]+"  ")
    if(valid)append(String.format(Locale.CHINA,"%d 分钟   %.1f%%",m,m!!*100.0/total!!))
    else append(m?.takeIf{it>0}?.let{"${it} 分钟"}?:"暂无数据")
   }
   if(!valid)append("\n分期数据不完整，暂不计算占比")
   number(v,"sleep_score")?.let{append("\n睡眠评分  "+it.toInt())}
  }
 }
}