package id.harness.hcbridge

import org.junit.Test
import org.junit.Assert.*
import org.json.JSONObject
import java.time.LocalDate
import java.io.*
import javax.crypto.spec.SecretKeySpec

class ArchiveTest {
 private val first=LocalDate.of(2024,3,1)
 @Test fun defaultAcrossYear(){
  assertEquals(LocalDate.of(2023,12,27),Journal.defaultStart(LocalDate.of(2024,1,3)))
 }
 @Test fun leapDay(){
  assertEquals(first.minusDays(1),Journal.defaultStart(first.plusDays(6)))
 }
 @Test fun customStart(){
  assertTrue(Journal.validStart(first,first))
  assertFalse(Journal.validStart(first.plusDays(1),first))
  assertTrue(Journal.validStart(first.minusYears(2),first))
  assertEquals(first,Journal.recentStart(first,first))
  assertNull(Journal.window(first.minusWeeks(1),first,first))
 }
 @Test fun retainedHistory(){
  val prior=first.minusDays(10)
  assertEquals(prior.withDayOfMonth(1),Journal.range(prior,0).first)
  assertEquals(first,Journal.window(prior,first.plusDays(10),first)!!.first)
 }
 private val t=Journal.start(first)
 @Test fun coverage(){
  val today=first.plusDays(480)
  var next=first
  var days=0
  while(true){
   val (a,b)=Journal.window(next,today,first)?:break
   assertEquals(next,a)
   assertTrue(b<=a.plusDays(5))
   next=b.plusDays(1)
   days++
   assertTrue(days<=81)
  }
  assertEquals(today.minusDays(1),next)
  assertEquals(first,Journal.window(first.minusDays(1),first.plusDays(7),first)!!.first)
 }
 @Test fun periods(){
  assertEquals(LocalDate.of(2024,1,1) to LocalDate.of(2024,12,31),Journal.range(first,2))
  assertEquals(LocalDate.of(2027,4,1) to LocalDate.of(2027,6,30),Journal.range(LocalDate.of(2027,5,3),1))
  assertEquals(LocalDate.of(2028,2,29),Journal.range(LocalDate.of(2028,2,4),0).second)
 }
 @Test fun sampleUpdate(){
  val a=Batch(t,t+86400)
  a.point("hr",t-1,20);a.point("hr",t+86400,70)
  a.point("hr",t,55);a.point("hr",t+70,65)
  a.point("steps",t,120);a.point("steps",t+3600,10)
  a.point("pressure",t+111,22);a.point("pressure",t,11)
  val b=Batch(t,t+86400)
  b.point("steps",t,140)
  b.point("hr",t,57)
  val o=Journal.merge(a.rows[first]!!,b.rows[first]!!)
  val r=Journal.row(first,o)
  assertEquals(Journal.header.size,r.size)
  assertEquals("150",r[1]);assertEquals("61",r[4]);assertEquals("22",r[8])
  assertEquals("",r[7]);assertEquals("",r[13]);assertEquals(1,a.rows.size)
  assertEquals(r,Journal.row(first,Journal.merge(o,b.rows[first]!!)))
 }
 @Test fun midnightSleep(){
  val batch=Batch(t,t+86400)
  batch.sleep(JSONObject("""{"total_duration":480,"sleep_rem_duration":120,"sleep_light_duration":240,"sleep_deep_duration":120,"awake_count":1,"sleep_awake_duration":10}"""),t-3600,t+25800)
  batch.sleep(JSONObject("""{"total_duration":10}"""),t+42000,t+42600)
  val r=Journal.row(first,batch.rows[first]!!)
  assertEquals("2024-02-29 23:00:00",r[11]);assertEquals("480",r[13])
  assertEquals("1",r[14]);assertEquals("25",r[21]);assertEquals("2",r.last())
 }
 @Test fun missingStages(){
  val batch=Batch(t,t+86400)
  batch.sleep(JSONObject("""{"total_duration":90,"sleep_rem_duration":0,"sleep_light_duration":0,"sleep_deep_duration":0}"""),t,t+5400)
  val r=Journal.row(first,batch.rows[first]!!)
  assertEquals("",r[21]);assertEquals("90",r[13])
 }
 @Test fun encryptedRecord(){
  val key=SecretKeySpec(ByteArray(32){it.toByte()},"AES")
  val a=SecureRow.seal(key,"day","secret".toByteArray())
  val b=SecureRow.seal(key,"day","secret".toByteArray())
  assertFalse(a.contentEquals(b));assertEquals("secret",String(SecureRow.open(key,"day",a)))
  assertTrue(runCatching{SecureRow.open(key,"other",a)}.isFailure)
  a[15]=(a[15]+1).toByte()
  assertTrue(runCatching{SecureRow.open(key,"day",a)}.isFailure)
 }
 @Test fun portableBackup(){
  val pwd="long archive password".toCharArray()
  val out=ByteArrayOutputStream()
  Backup.save(out,pwd,"a",listOf(first,first.plusDays(1))){JSONObject().put("stress",36)}
  val bytes=out.toByteArray()
  var n=0
  Backup.load(bytes.inputStream(),pwd,"a"){_,v->assertEquals(36,v.getInt("stress"));n++}
  assertEquals(2,n)
  assertTrue(runCatching{Backup.load(bytes.inputStream(),pwd,"b"){_,_->}}.isFailure)
  assertTrue(runCatching{Backup.load(bytes.inputStream(),"a wrong password".toCharArray(),"a"){_,_->}}.isFailure)
  assertTrue(runCatching{Backup.load(bytes.dropLast(1).toByteArray().inputStream(),pwd,"a"){_,_->}}.isFailure)
 }
}