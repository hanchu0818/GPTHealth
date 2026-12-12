package id.harness.hcbridge

import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

object Journal {
 val earliest=LocalDate.ofEpochDay(0)
 fun defaultStart(today:LocalDate)=today.minusDays(7)
 fun validStart(date:LocalDate,today:LocalDate)=date in earliest..today
 fun recentStart(first:LocalDate,today:LocalDate)=maxOf(first,today.minusDays(2))
 val zone=ZoneId.of("Asia/Shanghai")
 fun day(t:Long)=Instant.ofEpochSecond(t).atZone(zone).toLocalDate()
 fun start(d:LocalDate)=d.atStartOfDay(zone).toEpochSecond()
 fun stamp(t:Long)=Instant.ofEpochSecond(t).atZone(zone).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
 fun range(date:LocalDate,mode:Int):Pair<LocalDate,LocalDate>{
  val n=listOf(1,3,12)[mode]
  val a=date.withDayOfMonth(1).minusMonths(((date.monthValue-1)%n).toLong())
  return a to a.plusMonths(n.toLong()).minusDays(1)
 }
 fun window(cursor:LocalDate,today:LocalDate,first:LocalDate):Pair<LocalDate,LocalDate>?{
  val from=maxOf(cursor,first)
  val through=minOf(from.plusDays(5),today.minusDays(2))
  return if(from<=through)from to through else null
 }
 fun merge(old:JSONObject,patch:JSONObject):JSONObject{
  for(k in patch.keys()){
   val x=patch.opt(k)
   if(x is JSONObject)old.put(k,merge(old.optJSONObject(k)?:JSONObject(),x))
   else if(x!=null && x!=JSONObject.NULL)old.put(k,x)
  }
  return old
 }
 fun samples(o:JSONObject,k:String):List<Pair<Long,Double>>{
  val v=o.optJSONObject(k)?:return emptyList()
  return v.keys().asSequence().map{it.toLong() to v.getDouble(it)}.sortedBy{it.first}.toList()
 }
 fun main(o:JSONObject):JSONObject?{
  val ss=o.optJSONObject("sleep")?:return null
  return ss.keys().asSequence().map{ss.getJSONObject(it)}.maxByOrNull{it.getLong("end")-it.getLong("begin")}
 }
 fun fmt(n:Double?)=if(n==null||!n.isFinite())"" else String.format(Locale.US,"%.1f",n).removeSuffix(".0")
 fun field(o:JSONObject?,k:String)=o?.opt(k)?.takeIf{it!=JSONObject.NULL}?.toString().orEmpty()
 val header=listOf("日期_北京时间","步数","活动千卡","心率采样数","平均心率","最低心率","最高心率","压力日汇总","最近压力","最近压力时间","手填压力","主睡眠入睡","醒来","睡眠分钟","清醒次数","清醒分钟","深睡分钟","浅睡分钟","REM分钟","深睡百分比","浅睡百分比","REM百分比","睡眠评分","睡眠段数")
 fun row(date:LocalDate,o:JSONObject):List<String>{
  val hr=samples(o,"hr").map{it.second}
  val steps=samples(o,"steps")
  val pressure=samples(o,"pressure").lastOrNull()
  val s=main(o)
  fun time(k:String)=s?.optLong(k)?.takeIf{it>0}?.let{stamp(it)}.orEmpty()
  val keys=listOf("deep","light","rem")
  val total=s?.optInt("minutes")?:0
  val valid=total>0 && keys.all{field(s,it).isNotEmpty()} && kotlin.math.abs(keys.sumOf{s!!.optInt(it)}-total)<=1
  return listOf(date.toString(),if(steps.isEmpty())"" else fmt(steps.sumOf{it.second}),field(o,"cal"),if(hr.isEmpty())"" else hr.size.toString(),fmt(hr.average()),fmt(hr.minOrNull()),fmt(hr.maxOrNull()),field(o,"stress"),fmt(pressure?.second),pressure?.let{stamp(it.first)}.orEmpty(),field(o,"manual"),time("begin"),time("end"))+
   listOf("minutes","count","awake","deep","light","rem").map{field(s,it)}+
   keys.map{if(valid)fmt(s!!.optInt(it)*100.0/total) else ""}+listOf(field(s,"score"),o.optJSONObject("sleep")?.length()?.toString().orEmpty())
 }
 fun csv(fields:List<String>)=fields.joinToString(","){v->"\""+v.replace("\"","\"\"")+"\""}
}
class Batch(val from:Long,val until:Long) {
 val rows=sortedMapOf<LocalDate,JSONObject>()
 fun at(t:Long):JSONObject? {
  if(t !in from until until)return null
  return rows.getOrPut(Journal.day(t)){JSONObject()}
 }
 fun point(k:String,t:Long,value:Number){
  val o=at(t)?:return
  val m=o.optJSONObject(k)?:JSONObject()
  o.put(k,m.put(t.toString(),value))
 }
 fun sleep(v:JSONObject,b:Long,e:Long){
  if(!Policy.span(b,e,until))return
  val o=at(e)?:return
  val z=Details.normalized(v,b,e)
  val sessions=o.optJSONObject("sleep")?:JSONObject()
  sessions.put(b.toString(),Journal.merge(sessions.optJSONObject(b.toString())?:JSONObject(),z))
  o.put("sleep",sessions)
 }
}