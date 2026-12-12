package id.harness.hcbridge
import org.junit.Test
import org.junit.Assert.*
import org.json.JSONObject
class DetailTest {
 @Test fun summary(){
  val v=JSONObject("""{"total_duration":480,"sleep_rem_duration":120,"sleep_light_duration":240,"sleep_deep_duration":120,"awake_count":1,"sleep_awake_duration":10}""")
  val text=Details.sleep(v,1000,30400)
  for(s in listOf("8小时0分","25.0%","50.0%","25.0%","1次","10分钟"))assertTrue(text,text.contains(s))
  v.remove("sleep_rem_duration")
  assertFalse(Details.sleep(v,1000,30400).contains("%"))
 }
 @Test fun mainSleep(){
  val v=JSONObject("""{"sleep_rem_duration":120,"segment_details":[{"bedtime":1000,"wake_up_time":30400,"duration":480,"awake_count":1,"sleep_light_duration":240,"sleep_deep_duration":120}]}""")
  val (b,e,row)=Details.mainSleep(listOf(v),40000)!!
  assertTrue(Details.sleep(row,b,e).contains("25.0%"))
  v.getJSONArray("segment_details").put(JSONObject("""{"bedtime":33000,"wake_up_time":33800}"""))
  assertFalse(Details.mainSleep(listOf(v),40000)!!.third.has("sleep_rem_duration"))
 }
 @Test fun noMissingScores(){
  assertEquals("",Details.shortText("2030-01-01","无记录","14:00"))
  val msg=Details.shortText("2030-01-01","36（补录）","14:00")
  assertTrue(msg.contains("36（补录）"));assertFalse(msg.contains("14:00"))
 }
 @Test fun separateReadings(){
  assertNull(Details.stress(JSONObject("""{"stress":0}""")))
  val msg=Details.pressureSummary(36.0,27.0,"14:10","暂无记录")
  assertTrue(msg.contains("36.0（日汇总）") && msg.contains("27.0（最近采样 14:10）"))
  assertEquals("暂无记录",Details.pressureSummary(null,null,"","暂无记录"))
 }
 @Test fun mixed(){
  val msg=Details.shortText("2030-01-01","43（最近采样）","14:00")
  assertTrue(msg.contains("43") && msg.contains("14:00"))
 }
 @Test fun values(){
  val v=JSONObject("""{"stress":101,"calories":250}""")
  assertNull(Details.stress(v))
  assertEquals(250.0,Details.calories(v)!!,0.01)
  v.put("avg_stress",41)
  assertEquals(36.0,Details.stress(JSONObject("""{"avg_stress":36}"""))!!,0.01)
  assertEquals(41.0,Details.stress(v)!!,0.01)
 }
}