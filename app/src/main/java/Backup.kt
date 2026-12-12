package id.harness.hcbridge

import java.io.*
import java.security.SecureRandom
import java.time.LocalDate
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import java.util.zip.*
import org.json.JSONObject

object Backup {
 private const val format="GPTH2"
 private fun derive(password:CharArray,salt:ByteArray):SecretKeySpec {
  require(password.size>=10)
  val p=PBEKeySpec(password,salt,600000,256)
  return try{SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(p).encoded,"AES")}finally{p.clearPassword()}
 }
 fun save(out:OutputStream,pwd:CharArray,id:String,days:List<LocalDate>,read:(LocalDate)->JSONObject){
  require(days.isNotEmpty())
  val salt=ByteArray(16).also{SecureRandom().nextBytes(it)}
  val key=derive(pwd,salt)
  val o=DataOutputStream(out.buffered())
  o.writeUTF(format);o.write(salt);o.writeInt(days.size)
  days.forEachIndexed{i,d->
   val zipped=ByteArrayOutputStream()
   GZIPOutputStream(zipped).use{it.write((d.toString()+"\n"+read(d)).toByteArray())}
   val payload=SecureRow.seal(key,"$format/$id/${days.size}/$i",zipped.toByteArray())
   require(payload.size<=4194304)
   o.writeInt(payload.size);o.write(payload)
  }
  o.flush()
 }
 fun load(input:InputStream,pwd:CharArray,id:String,write:(LocalDate,JSONObject)->Unit){
  val ins=DataInputStream(input.buffered())
  require(ins.readUTF()==format)
  val key=derive(pwd,ByteArray(16).also{ins.readFully(it)})
  val count=ins.readInt()
  require(count in 1..100000)
  repeat(count){i->
   val size=ins.readInt()
   require(size in 28..4194304)
   val raw=SecureRow.open(key,"$format/$id/$count/$i",ByteArray(size).also{ins.readFully(it)})
   val plain=GZIPInputStream(raw.inputStream()).bufferedReader().use{it.readText()}
   val d=LocalDate.parse(plain.substringBefore('\n'))
   require(d>=Journal.earliest)
   write(d,JSONObject(plain.substringAfter('\n')))
  }
  check(ins.read()==-1)
 }
}