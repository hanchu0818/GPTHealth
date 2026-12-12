package id.harness.hcbridge

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.*
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.metadata.*
import androidx.work.*
import id.harness.hcbridge.logic.SleepStages
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

val sleepP=HealthPermission.getWritePermission(SleepSessionRecord::class)
val pulseP=HealthPermission.getWritePermission(HeartRateRecord::class)
val stepsP=HealthPermission.getWritePermission(StepsRecord::class)
val kcalP=HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class)
val perms=setOf(sleepP,pulseP,stepsP,kcalP)
val device=Device(Device.TYPE_FITNESS_BAND,"Xiaomi","Smart Band 9")
val guard=Mutex()
fun whenAt(t:Long)=Instant.ofEpochSecond(t).atZone(Journal.zone).format(DateTimeFormatter.ofPattern("MM/dd HH:mm"))
fun Context.info()=getSharedPreferences("sync",0)
fun Context.note(msg:String){info().edit().putString("status",msg).apply()}
@Synchronized fun Context.vault():SharedPreferences {
 val key=MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
 return EncryptedSharedPreferences.create(this,"vault",key,EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
}
fun Context.plan(immediate:Boolean=true) {
 val manager=WorkManager.getInstance(this)
 val network=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
 val job=PeriodicWorkRequestBuilder<Transfer>(15,TimeUnit.MINUTES).setConstraints(network).build()
 manager.enqueueUniquePeriodicWork("periodic",ExistingPeriodicWorkPolicy.KEEP,job)
 if(immediate) manager.enqueueUniqueWork("now",ExistingWorkPolicy.KEEP,OneTimeWorkRequestBuilder<Transfer>().setConstraints(network).build())
}
class Transfer(c:Context,p:WorkerParameters):CoroutineWorker(c,p) {
 override suspend fun doWork():Result=withContext(Dispatchers.IO) {
  guard.withLock {
   val ctx=applicationContext
   try {
    val prefs=ctx.info()
    if(!prefs.getBoolean("active",false))return@withLock Result.success()
    val now=Instant.now().epochSecond
    val client=HealthConnectClient.getOrCreate(ctx)
    val allowed=client.permissionController.getGrantedPermissions().intersect(perms)
    if(allowed.isEmpty()){ctx.note("请先授权写入健康数据");return@withLock Result.success()}
    val secure=ctx.vault()
    val uid=secure.getString("uid",null) ?: error("login")
    val token=secure.getString("token",null) ?: error("login")
    ctx.note("正在从小米云读取…")
    val session=CloudApi.login(uid,token)
    check(session.userId==uid && secure.edit().putString("token",session.passToken).commit())
    val zone=Journal.zone
    val enabled=prefs.getBoolean("details",false)
    val summary=mutableListOf<String>()
    Book(ctx,uid).use{book->
    val first=book.first()
    suspend fun window(begin:LocalDate,time:Long,history:Boolean):Boolean{
    val startAt=Journal.start(begin)
    val batch=Batch(startAt,time)
    var complete=true
    val notes=mutableListOf<String>()
    fun dt(t:Long)=Instant.ofEpochSecond(t)
    fun off(t:Long)=zone.rules.getOffset(dt(t))
    fun meta(id:String)=Metadata.autoRecorded(device,id,now)
    suspend fun copy(perm:String,name:String,load:suspend (Long)->String){
      if(perm !in allowed)return
      try{
       notes.add(name+load(startAt))
      }catch(e:CancellationException){throw e}
       catch(e:CloudApi.AuthException){throw e}
       catch(e:Exception){complete=false;notes.add(name+"失败 ("+e.javaClass.simpleName+")")}
    }

    copy(sleepP,"睡眠"){from->
      val rawSleep=CloudApi.fetchValues(session,"sleep",from-86400,time).filter{(_,v)->
       val e=v.optLong("device_wake_up_time").takeIf{it>0}?:v.optLong("wake_up_time")
       e in from until time
      }
      if(enabled && !history){
       val best=rawSleep.mapNotNull{(_,v)->
        val b=v.optLong("bedtime")
        val e=v.optLong("device_wake_up_time").takeIf{it>0} ?: v.optLong("wake_up_time")
        if(Policy.span(b,e,time))Triple(b,e,v) else null
       }.maxWithOrNull(compareBy<Triple<Long,Long,org.json.JSONObject>>{dt(it.second).atZone(zone).toLocalDate()}.thenBy{it.second-it.first})
       secure.edit().putString("sleep",best?.let{Details.sleep(it.third,it.first,it.second)}).apply()
      }
      val nights=rawSleep.mapNotNull { (_,v)->
        val b=v.optLong("bedtime")
        val e=v.optLong("device_wake_up_time").takeIf{it>0} ?: v.optLong("wake_up_time")
        if(!Policy.span(b,e,time))return@mapNotNull null
        batch.sleep(v,b,e)
        var edge=b
        val stages=SleepStages.fromXiaomiItems(v.optJSONArray("items"),b,e).mapNotNull stage@{ part->
          val a=maxOf(edge,part.start)
          if(a>=part.end)return@stage null
          edge=part.end
          SleepSessionRecord.Stage(dt(a),dt(edge),part.type)
        }
        SleepSessionRecord(dt(b),off(b),dt(e),off(e),metadata=meta("sl-"+b),stages=stages)
      }.distinctBy{it.startTime}
      if(nights.isEmpty()) "暂无" else {
        client.insertRecords(nights)
        "最近结束 "+whenAt(nights.maxOf{it.endTime.epochSecond})
      }
    }
    copy(pulseP,"心率"){from->
      val rows=CloudApi.fetchHeartRate(session,from/900*900,time).filter{it.first in from until time}.distinctBy{it.first}
      rows.forEach{batch.point("hr",it.first,it.second)}
      val records=rows.groupBy { it.first/900*900 }.map{ (t,items)->
        val end=minOf(t+900,time)
        HeartRateRecord(dt(t),off(t),dt(end),off(end),items.map{HeartRateRecord.Sample(dt(it.first),it.second)},meta("hr-"+t))
      }
      records.chunked(150).forEach{client.insertRecords(it)}
      if(rows.isEmpty()) "暂无" else "最近 "+whenAt(rows.last().first)
    }
    copy(stepsP,"步数"){from->
      val raw=CloudApi.fetchValues(session,"steps",from/3600*3600,time)
      val records=raw.filter{it.first in from until time}.groupBy{it.first/3600*3600}.mapNotNull{(t,items)->
        val count=items.sumOf{it.second.optLong("steps")}
        if(count !in 1L..100000L)return@mapNotNull null
        val end=minOf(time,t+3600)
        batch.point("steps",t,count)
        StepsRecord(dt(t),off(t),dt(end),off(end),count,meta("steps-"+t))
      }
      records.chunked(100).forEach{client.insertRecords(it)}
      if(records.isEmpty()) "暂无" else "已写入 "+records.size+" 个时段"
    }
    val today=Journal.day(time-1)


    if(enabled || kcalP in allowed){
     try{
      val start=startAt
      val days=CloudApi.fetchValues(session,"calories",start,time,true)
        .filter{it.first in start until time}.groupBy{dt(it.first).atZone(zone).toLocalDate()}
      val values=days.mapNotNull{(day,rows)->
       val energy=Details.calories(rows.last().second) ?: return@mapNotNull null
       val t=day.atStartOfDay(zone).toEpochSecond()
       val end=minOf(day.plusDays(1).atStartOfDay(zone).toEpochSecond(),time)
       if(t>=end)return@mapNotNull null
       day to energy
      }.toMap()
      values.forEach{(d,v)->batch.at(Journal.start(d))?.put("cal",v)}
      if(enabled && !history)secure.edit().putString("cal",values[today]?.let{"$it 千卡"}?:"暂无数据").apply()
      if(kcalP in allowed){
       val recs=values.map{(day,k)->
        val t=day.atStartOfDay(zone).toEpochSecond()
        val end=minOf(day.plusDays(1).atStartOfDay(zone).toEpochSecond(),time)
        ActiveCaloriesBurnedRecord(startTime=dt(t),startZoneOffset=off(t),endTime=dt(end),endZoneOffset=off(end),energy=androidx.health.connect.client.units.Energy.kilocalories(k),metadata=meta("active-"+t))
       }
       if(recs.isNotEmpty())client.insertRecords(recs)
       notes.add("活动热量 "+recs.size+" 天")
      }
     }catch(e:CancellationException){throw e}
      catch(e:CloudApi.AuthException){throw e}
      catch(e:Exception){complete=false;notes.add("活动热量同步失败")}
    }
    suspend fun extra(name:String,block:()->Unit){
     try{block()}catch(e:CancellationException){throw e}
     catch(e:CloudApi.AuthException){throw e}
     catch(e:Exception){complete=false;notes.add(name+"未完成")}
    }
    if(sleepP in allowed)extra("睡眠汇总"){
     val days=CloudApi.fetchValues(session,"sleep",startAt,time,true)
     for((_,data) in days){
      val (b,e,v)=Details.mainSleep(listOf(data),time)?:continue
      batch.sleep(v,b,e)
      if(enabled && !history && Journal.day(e)==today)secure.edit().putString("sleep",Details.sleep(v,b,e)).apply()
     }
    }
    if(enabled){
     extra("压力汇总"){
      for((t,v) in CloudApi.fetchValues(session,"stress",startAt,time,true)){
       Details.stress(v)?.let{batch.at(t)?.put("stress",it)}
      }
     }
     extra("压力采样"){
      for((t,v) in CloudApi.fetchValues(session,"stress",startAt,time)){
       Details.stress(v)?.let{batch.point("pressure",t,it)}
      }
     }
    }
    book.save(batch)
    if(!history){
     summary.addAll(notes)
     if(enabled){
      val m=secure.getString("manual","").orEmpty().split('|')
      val d=runCatching{LocalDate.parse(m.first())}.getOrNull()
      val n=m.getOrNull(1)?.toIntOrNull()
      if(d!=null && d>=first && d<=today && n!=null && n in 1..100)book.manual(d,n)
      val o=book.read(today)
      val sample=Journal.samples(o,"pressure").lastOrNull()
      val sv=Details.pressureSummary(Details.number(o,"stress"),sample?.second,sample?.let{whenAt(it.first)}?:"","今天暂无记录")
      secure.edit().putString("stress",sv).putString("checked",whenAt(now)).putString("day",today.toString()).apply()
     }
    }else if(!complete)summary.add("补录待重试  "+notes.filter{it.contains("失败")||it.contains("未完成")}.joinToString("、"))
    return complete
    }
    val today=Journal.day(now)
    val recent=Journal.recentStart(first,today)
    val flags=allowed.sorted().joinToString(",")+"|"+enabled
    if(secure.getString("archivedTypes",null)!=flags){
     book.advance(first)
     check(secure.edit().putString("archivedTypes",flags).commit())
    }
    val next=book.cursor(first)
    val ok=window(recent,now,false)
    val gap=Journal.window(next,today,first)
    if(gap!=null){
     val (a,b)=gap
     if(window(a,Journal.start(b.plusDays(1)),true)){
      book.advance(b.plusDays(1))
      summary.add("已检查历史  $a 至 $b")
     }
    }else if(ok && next<=today)book.advance(today)
    val dates=book.dates()
    summary.add("本地档案  "+dates.size+" 天"+(dates.lastOrNull()?.let{" · 最早 $it"}?:""))
    if(Journal.window(book.cursor(first),today,first)!=null)summary.add("后续同步将继续补录")
    }
    ctx.note(whenAt(now)+"  同步检查完成\n"+summary.joinToString("\n"))
    Result.success()
   } catch(e:CancellationException){throw e}
     catch(e:CloudApi.AuthException){ctx.note("小米授权已失效，请重新登录"); Result.success()}
     catch(e:Exception){ctx.note("未完成同步 · "+e.javaClass.simpleName+"\n请检查网络、登录及健康权限");Result.success()}
  }
 }
}
