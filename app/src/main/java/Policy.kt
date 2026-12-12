package id.harness.hcbridge
import java.net.URI
object Policy {
 fun trusted(url:String, login:Boolean=false):Boolean = runCatching {
    val u=URI(url)
    val host=u.host ?: return false
    val account=host=="account.xiaomi.com" || host.endsWith(".account.xiaomi.com")
    u.scheme=="https" && u.rawUserInfo==null && u.port in listOf(-1,443) &&
        (account || (!login && host in listOf("hlth.io.mi.com","sts-hlth.io.mi.com")))
 }.getOrDefault(false)
 fun span(b:Long,e:Long,now:Long)=b>0 && e>b && e<=now && e-b<=86400
}
