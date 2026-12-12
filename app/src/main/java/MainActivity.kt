package id.harness.hcbridge

import android.app.*
import android.content.*
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.lifecycleScope
import androidx.work.WorkManager
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock

const val explanation="GPT健康是个人使用的非官方工具。登录后保存小米账号的会话凭证，用于读取小米健康云。凭证以 Android Keystore 保护的密钥加密，仅保存在手机应用内。\n\n只向 Health Connect 写入你授权的睡眠、心率、步数和活动热量，不读取其他应用的健康数据。首次默认回溯 7 天，可在个人健康档案中调整，按账号在手机长期加密保存健康内容。日期索引保留在应用私有目录。压力仅进入本机档案，需开启健康详情。退出仍保留历史；卸载或清除数据前请先加密备份。若已有其他工具同步相同指标，可能出现重复。\n\n其他应用（包括 ChatGPT）需要单独获得你的读取许可。退出将停止后台任务并清除本应用的凭证。已写入的数据与浏览器登录状态需分别管理。"
class Privacy: Activity(){
 override fun onCreate(b:Bundle?){
  super.onCreate(b)
  setContentView(ScrollView(this).apply{addView(TextView(context).apply{
   setPadding(56,150,56,120);textSize=17f;setLineSpacing(8f,1f);text="数据与权限\n\n"+explanation
  })})
 }
}
class MainActivity: ComponentActivity(){
 private lateinit var history:Button
 private lateinit var detail:TextView
 private lateinit var share:Button
 private lateinit var manual:Button
 private lateinit var toggle:Button
 private lateinit var state:TextView
 private lateinit var auth:Button
 private lateinit var connect:Button
 private lateinit var sync:Button
 private lateinit var logout:Button
 private lateinit var box:LinearLayout
 private var busy=false
 private var available=false
 private var allowed=setOf<String>()
 private val grant=registerForActivityResult(PermissionController.createRequestPermissionResultContract()){refresh()}
 private val listener=SharedPreferences.OnSharedPreferenceChangeListener{_,_->render()}
 private val teal=Color.rgb(9,75,74)
 private val cream=Color.rgb(244,247,243)
 private fun px(n:Int)=(resources.displayMetrics.density*n).toInt()
 private fun add(v:View,gap:Int=10){
  box.addView(v,LinearLayout.LayoutParams(-1,-2).apply{topMargin=px(gap)})
 }
 private fun label(t:String,size:Float,color:Int=teal):TextView{
  val v=TextView(this).apply{text=t;textSize=size;setTextColor(color);setLineSpacing(px(3).toFloat(),1f)}
  add(v);return v
 }
 private fun button(t:String,action:()->Unit):Button {
  val b=Button(this).apply{
   text=t;textSize=16f;isAllCaps=false;minHeight=px(52)
   setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled),intArrayOf()),intArrayOf(Color.LTGRAY,Color.WHITE)))
   background=GradientDrawable().apply{setColor(teal);cornerRadius=px(15).toFloat()}
   setOnClickListener{action()}
  }
  add(b,12);return b
 }
 override fun onCreate(b:Bundle?){
  super.onCreate(b)
  val scroll=ScrollView(this).apply{setBackgroundColor(cream)}
  box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(px(24),px(32),px(24),px(32))}
  scroll.addView(box)
  scroll.setOnApplyWindowInsetsListener{v,i->v.setPadding(i.systemWindowInsetLeft,i.systemWindowInsetTop,i.systemWindowInsetRight,i.systemWindowInsetBottom);i}
  setContentView(scroll)
  label("小米手环 9     /     Health Connect",14f)
  label("GPT健康",32f).paint.isFakeBoldText=true
  state=label("",16f).apply{
   setPadding(px(18),px(18),px(18),px(18))
   background=GradientDrawable().apply{setColor(Color.rgb(219,237,229));cornerRadius=px(18).toFloat()}
  }
  history=button("个人健康档案    ·    查看与备份  ›"){
   startActivity(Intent(this,HistoryActivity::class.java))
  }
  label("首次默认回溯 7 天，可在个人健康档案中修改起始日期。开启健康详情可记录压力。卸载或换机前请先加密备份。",14f)
  detail=label("",16f).apply{
   setPadding(px(16),px(14),px(16),px(14))
   background=GradientDrawable().apply{setColor(Color.WHITE);cornerRadius=px(16).toFloat()}
   setTextIsSelectable(true)
  }
  toggle=button("开启健康详情"){
   val on=info().getBoolean("details",false)
   AlertDialog.Builder(this).setTitle(if(on)"关闭健康详情" else "开启健康详情")
    .setMessage(if(on)"清除首页摘要，暂停采集压力。历史档案仍保留，已授权的系统写入继续。" else "从小米云读取压力值、活动热量与睡眠，在手机内长期加密保存。压力值保存在本机，可预览并手动分享。")
    .setPositiveButton("确认"){_,_->lifecycleScope.launch{
     withContext(Dispatchers.IO){guard.withLock{
      if(on){val ed=vault().edit();listOf("day","stress","vital","cal","sleep","pai","manual","checked").forEach{ed.remove(it)};ed.commit()}
      if(!on)vault().getString("uid",null)?.let{uid->Book(this@MainActivity,uid).use{it.advance(it.first())}}
      info().edit().putBoolean("details",!on).commit()
     }}
     render();if(!on)plan()
    }}.setNegativeButton("取消",null).show()
  }
  share=button("预览并分享压力值"){
   val q=vault()
   val d=java.time.LocalDate.now(Journal.zone).toString()
   val m=q.getString("manual","")!!.split('|')
   val fresh=q.getString("day","")==d
   fun item(k:String,i:Int):String{
    val s=if(m.first()==d)m.getOrNull(i) else null
    return if(!s.isNullOrBlank())"$s（补录）" else if(fresh)q.getString(k,"").orEmpty() else ""
   }
   val msg=Details.shortText(d,item("stress",1),q.getString("checked","").orEmpty())
   if(msg.isEmpty())Toast.makeText(this,"今天还没有可分享的数值，请先同步或补录。",Toast.LENGTH_LONG).show()
   else AlertDialog.Builder(this).setTitle("仅分享下列内容").setMessage(msg)
    .setPositiveButton("选择应用"){_,_->
     val intent=Intent(Intent.ACTION_SEND).apply{type="text/plain";putExtra(Intent.EXTRA_TEXT,msg)}
     startActivity(Intent.createChooser(intent,"分享给 ChatGPT 或其他应用"))
    }.setNegativeButton("取消",null).show()
  }
  manual=button("补录今日压力值"){
   val previous=vault().getString("manual","")!!.split('|')
   val inputs=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(px(22),0,px(22),0)}
   fun field(h:String)=EditText(this).apply{hint=h;inputType=2;inputs.addView(this)}
   val s=field("压力值 1 至 100")
   if(previous.first()==java.time.LocalDate.now(Journal.zone).toString()){
    s.setText(previous.getOrNull(1))
   }
   AlertDialog.Builder(this).setTitle("今日补录，留空清除该项").setView(inputs)
    .setPositiveButton("保存"){_,_->
     val a=s.text.toString()
     if((a.isNotEmpty() && a.toIntOrNull() !in 1..100)){
      Toast.makeText(this,"请检查输入范围",Toast.LENGTH_SHORT).show()
     }else{
      val q=vault()
      val uid=q.getString("uid",null)?:return@setPositiveButton
      val date=java.time.LocalDate.now(Journal.zone)
      lifecycleScope.launch{
       try{
        withContext(Dispatchers.IO){guard.withLock{
         check(q.getString("uid",null)==uid)
         Book(this@MainActivity,uid).use{it.manual(date,a.toIntOrNull())}
         check(q.edit().putString("manual",date.toString()+"|"+a).commit())
        }}
        render()
       }catch(e:Exception){note("补录未完成，请重试")}
      }
     }
    }.setNegativeButton("取消",null).show()
  }
  connect=button("1   授权写入健康数据"){
    runCatching{
     if(!available)startActivity(Intent("androidx.health.ACTION_HEALTH_CONNECT_SETTINGS"))
     else if(allowed.size==perms.size)startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
     else grant.launch(perms)
    }.onFailure{note("请在系统设置中搜索 Health Connect，检查应用权限。")}
  }
  auth=button("2   浏览器登录小米账号"){
    AlertDialog.Builder(this).setTitle("登录前请确认").setMessage(explanation)
     .setPositiveButton("继续登录"){_,_->login()}.setNegativeButton("取消",null).show()
  }
  sync=button("立即同步"){note("已排队，正在等待网络和系统调度…");plan()}
  label("小米运动健康上传后，本应用约每 15 分钟检查一次。省电策略可能延后同步。登录后请回到此页查看结果。",14f)
  label("数据与权限说明   ›",16f).apply{setPadding(0,px(12),0,px(12));setOnClickListener{startActivity(Intent(this@MainActivity,Privacy::class.java))}}
  logout=button("停止同步并退出"){
   AlertDialog.Builder(this).setMessage("清除本机登录凭证并停止同步？档案仍保留，同一账号再次登录可查看。")
    .setNegativeButton("取消",null).setPositiveButton("退出"){_,_->signout()}.show()
  }
  if(info().getBoolean("active",false))runCatching{
   val q=vault()
   val old=q.getString("manual","").orEmpty().split('|')
   val cleanup=q.edit().remove("vital").remove("pai")
   if(old.size>2)cleanup.putString("manual",old.take(2).joinToString("|"))
   cleanup.apply()
  }
  info().registerOnSharedPreferenceChangeListener(listener)
  render()
 }
 override fun onDestroy(){info().unregisterOnSharedPreferenceChangeListener(listener);super.onDestroy()}
 override fun onResume(){super.onResume();refresh()}
 private fun refresh(){
  lifecycleScope.launch{
   available=runCatching{HealthConnectClient.getSdkStatus(this@MainActivity)==HealthConnectClient.SDK_AVAILABLE}.getOrDefault(false)
   allowed=if(available)runCatching{HealthConnectClient.getOrCreate(this@MainActivity).permissionController.getGrantedPermissions().intersect(perms)}.getOrDefault(emptySet()) else emptySet()
   render()
  }
 }
 private fun render(){
  val active=info().getBoolean("active",false)
  history.visibility=if(active)View.VISIBLE else View.GONE
  val show=active && info().getBoolean("details",false)
  toggle.visibility=if(active)View.VISIBLE else View.GONE
  toggle.text=if(show)"关闭并清除健康详情" else "开启健康详情"
  manual.visibility=if(show)View.VISIBLE else View.GONE
  share.visibility=manual.visibility
  detail.visibility=manual.visibility
  if(show)detail.text=runCatching{
   val q=vault()
   val d=java.time.LocalDate.now(Journal.zone).toString()
   val m=q.getString("manual","")!!.split('|')
   fun value(key:String,i:Int):String{
    val extra=if(m.first()==d && i>0)m.getOrNull(i) else null
    if(!extra.isNullOrBlank())return "$extra（补录）"
    return if(q.getString("day","")==d)q.getString(key,null)?:"暂无数据" else "等待同步"
   }
   (if(q.getString("day","")==d)q.getString("checked",null)?.let{"查询于 $it\n"}.orEmpty() else "")+"今日  $d\n压力值  "+value("stress",1)+
    "\n活动热量  "+value("cal",0)+"\n\n最近主睡眠\n"+q.getString("sleep","暂无数据")
  }.getOrDefault("读取详情失败")
  val titles=mapOf(sleepP to "睡眠",pulseP to "心率",stepsP to "步数",kcalP to "活动热量")
  val top=when{
   !available->"Health Connect 暂不可用，请检查系统和 Google Play 服务"
   allowed.isEmpty()->"等待健康数据写入授权"
   else->"可写入  ·  "+allowed.mapNotNull{titles[it]}.joinToString("、")
  }
  state.text=top+"\n"+info().getString("status","优先开启睡眠，心率与步数按需选择。")
  connect.text=if(!available)"检查 Health Connect" else if(allowed.size==perms.size)"管理健康权限" else "1   授权写入健康数据"
  auth.isEnabled=!busy && allowed.isNotEmpty()
  auth.text=if(active)"重新登录小米账号" else "2   浏览器登录小米账号"
  sync.isEnabled=active && !busy && allowed.isNotEmpty()
  logout.visibility=if(active)View.VISIBLE else View.GONE
  logout.isEnabled=!busy
 }
 private fun login(){
  busy=true;render()
  lifecycleScope.launch{
   try{
    note("正在获取小米登录页…")
    val q=withContext(Dispatchers.IO){CloudApi.fetchQr()}
    check(Policy.trusted(q.loginUrl,true) && Policy.trusted(q.lpUrl,true))
    note("等待小米官网确认，请勿分享登录链接。")
    startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(q.loginUrl)).addCategory(Intent.CATEGORY_BROWSABLE))
    val pair=withContext(Dispatchers.IO){CloudApi.pollQr(q.lpUrl,240)}
    if(pair==null){note("授权已超时，请重新登录。");return@launch}
    withContext(Dispatchers.IO){
     guard.withLock{
      val s=vault()
      Book(this@MainActivity,pair.first).use{it.first()}
      val same=s.getString("uid",null)==pair.first
      val details=same && info().getBoolean("details",false)
      val ed=s.edit()
      if(!same)ed.clear()
      check(ed.putString("uid",pair.first).putString("token",pair.second).commit())
      info().edit().clear().putBoolean("details",details).putBoolean("active",true).putString("status","已登录，等待首次同步…").commit()
     }
    }
    plan()
   }catch(e:CancellationException){throw e}
    catch(e:Exception){note("登录未完成 · "+e.javaClass.simpleName+"\n请检查浏览器和网络，再次登录。")}
    finally{busy=false;render()}
  }
 }
 private fun signout(){
  busy=true;render()
  lifecycleScope.launch{
   try{
    WorkManager.getInstance(this@MainActivity).apply{cancelUniqueWork("periodic");cancelUniqueWork("now")}
    withContext(Dispatchers.IO){guard.withLock{
      info().edit().clear().commit()
      check(vault().edit().clear().commit())
    }}
    note("已停止同步并清除本机登录凭证。")
   }catch(e:Exception){note("退出未完成，请在系统设置中清除本应用数据。")}
   finally{busy=false;render()}
  }
 }
}
