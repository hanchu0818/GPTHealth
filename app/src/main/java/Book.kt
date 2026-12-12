package id.harness.hcbridge

import android.content.*
import android.database.sqlite.*
import android.security.keystore.*
import org.json.JSONObject
import java.time.LocalDate
import java.security.*
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec

object SecureRow {
 fun seal(key:SecretKey,aad:String,plain:ByteArray):ByteArray{
  val c=Cipher.getInstance("AES/GCM/NoPadding")
  c.init(Cipher.ENCRYPT_MODE,key)
  check(c.iv.size==12)
  c.updateAAD(aad.toByteArray())
  return c.iv+c.doFinal(plain)
 }
 fun open(key:SecretKey,aad:String,data:ByteArray):ByteArray{
  require(data.size>=28)
  val c=Cipher.getInstance("AES/GCM/NoPadding")
  c.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,data,0,12))
  c.updateAAD(aad.toByteArray())
  return c.doFinal(data,12,data.size-12)
 }
}
class Book(ctx:Context,uid:String):SQLiteOpenHelper(ctx,"archive-"+owner(uid)+".db",null,1){
 companion object{
  fun owner(uid:String):String{
   require(uid.isNotBlank())
   return MessageDigest.getInstance("SHA-256").digest(("gpthealth:v1:"+uid).toByteArray()).joinToString(""){"%02x".format(it)}
  }
 }
 val id=owner(uid)
 private val key by lazy {
  val alias="health."+id
  val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
  (store.getKey(alias,null) as? SecretKey) ?: run{
   check(readableDatabase.rawQuery("SELECT 1 FROM days LIMIT 1",null).use{!it.moveToFirst()})
   val gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore")
   gen.init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
   gen.generateKey()
  }
 }
 override fun onCreate(db:SQLiteDatabase){
  db.execSQL("CREATE TABLE days(d TEXT PRIMARY KEY, v BLOB NOT NULL)")
  db.execSQL("CREATE TABLE state(k TEXT PRIMARY KEY,v TEXT NOT NULL)")
 }
 override fun onUpgrade(db:SQLiteDatabase,old:Int,new:Int){error("schema")}
 // Persist once per account, including upgrades from databases with only a cursor.
 fun first():LocalDate {
  val today=LocalDate.now(Journal.zone)
  writableDatabase.execSQL("INSERT OR IGNORE INTO state VALUES('start',?)",arrayOf(Journal.defaultStart(today).toString()))
  return readableDatabase.rawQuery("SELECT v FROM state WHERE k='start'",null).use{
   check(it.moveToFirst())
   LocalDate.parse(it.getString(0))
  }
 }
 fun restart(date:LocalDate)=atomic{
  require(Journal.validStart(date,LocalDate.now(Journal.zone)))
  writableDatabase.execSQL("INSERT OR REPLACE INTO state VALUES('start',?)",arrayOf(date.toString()))
  advance(date)
 }
 fun cursor(start:LocalDate)=readableDatabase.rawQuery("SELECT v FROM state WHERE k='next'",null).use{if(it.moveToFirst())LocalDate.parse(it.getString(0)) else start}
 fun advance(d:LocalDate){writableDatabase.execSQL("INSERT OR REPLACE INTO state VALUES('next',?)",arrayOf(d.toString()))}
 fun dates()=readableDatabase.rawQuery("SELECT d FROM days ORDER BY d DESC",null).use{c->buildList{while(c.moveToNext())add(LocalDate.parse(c.getString(0)))}}
 fun read(d:LocalDate)=readableDatabase.rawQuery("SELECT v FROM days WHERE d=?",arrayOf(d.toString())).use{c->
  if(c.moveToFirst())JSONObject(String(SecureRow.open(key,id+d,c.getBlob(0)),Charsets.UTF_8)) else JSONObject()
 }
 fun write(d:LocalDate,value:JSONObject){
  require(d>=Journal.earliest)
  if(value.length()==0){writableDatabase.delete("days","d=?",arrayOf(d.toString()));return}
  writableDatabase.execSQL("INSERT OR REPLACE INTO days VALUES(?,?)",arrayOf(d.toString(),SecureRow.seal(key,id+d,value.toString().toByteArray())))
 }
 fun atomic(block:()->Unit){
  val db=writableDatabase
  db.beginTransaction()
  try{block();db.setTransactionSuccessful()}finally{db.endTransaction()}
 }
 fun save(batch:Batch)=atomic{
  for((d,v) in batch.rows)if(v.length()>0)write(d,Journal.merge(read(d),v))
 }
 fun manual(d:LocalDate,value:Int?)=atomic{
  val o=read(d)
  if(value==null)o.remove("manual") else o.put("manual",value)
  write(d,o)
 }
}