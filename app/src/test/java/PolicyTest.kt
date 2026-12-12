package id.harness.hcbridge
import org.junit.Test
import org.junit.Assert.*
class PolicyTest {
 @Test fun rejectsOtherHosts(){
  for (s in listOf("http://account.xiaomi.com","https://evilaccount.xiaomi.com","https://account.xiaomi.com.example.org","https://account.xiaomi.com@evil.test","https://hlth.io.mi.com:8080","file:///tmp/a")) assertFalse(Policy.trusted(s))
  assertFalse(Policy.trusted("https://hlth.io.mi.com",true))
 }
 @Test fun xiaomiAddresses(){
  assertTrue(Policy.trusted("https://ak.account.xiaomi.com/path",true))
  assertTrue(Policy.trusted("https://hlth.io.mi.com"))
 }
 @Test fun onlyFinishedSleep(){
  assertTrue(Policy.span(10,200,210))
  assertFalse(Policy.span(10,220,210))
  assertFalse(Policy.span(10,0,210))
  assertFalse(Policy.span(200,100,210))
 }
}
