package id.harness.hcbridge

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import org.json.JSONObject

class HistoryActivity:ComponentActivity(){
 private val green=Color.rgb(9,75,74)
 private val pale=Color.rgb(218,238,230)
 private val now get()=LocalDate.now(Journal.zone)
 private var anchor=now
 private var mode=0
 private lateinit var list:LinearLayout
 private lateinit var header:TextView
 private lateinit var stats:TextView
 private lateinit var range:TextView
 private lateinit var export:Button
 private lateinit var owner:String
 private var generation=0
 private var selected:Pair<LocalDate,LocalDate>?=null
 private fun px(x:Int)=(resources.displayMetrics.density*x).toInt()
 private fun box(horizontal:Boolean=false)=LinearLayout(this).apply{orientation=if(horizontal)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL}
 private fun LinearLayout.add(v:View,gap:Int=8){
  addView(v,LinearLayout.LayoutParams(if(orientation==LinearLayout.HORIZONTAL)0 else -1,-2,if(orientation==LinearLayout.HORIZONTAL)1f else 0f).apply{topMargin=px(gap);if(orientation==LinearLayout.HORIZONTAL)setMargins(px(2),px(gap),px(2),0)})
 }
 private fun LinearLayout.label(s:String,size:Int=15,bold:Boolean=false)=TextView(context).also{
  it.text=s;it.textSize=size.toFloat();it.setTextColor(green);it.paint.isFakeBoldText=bold;it.setLineSpacing(px(3).toFloat(),1f);add(it)
 }
 private fun rounded(c:Int)=GradientDrawable().apply{setColor(c);cornerRadius=px(16).toFloat()}
 private fun LinearLayout.action(s:String,dark:Boolean=false,f:()->Unit)=Button(context).also{
  it.text=s;it.isAllCaps=false;it.textSize=14f;it.setTextColor(if(dark)Color.WHITE else green)
  it.background=rounded(if(dark)green else pale);it.minHeight=px(46);it.setPadding(px(5),px(8),px(5),px(8))
  it.setOnClickListener{f()};add(it)
 }
 private fun toast(t:String)=Toast.makeText(this,t,Toast.LENGTH_LONG).show()
 private fun <T> job(task:(Book)->T,done:(T)->Unit){
  lifecycleScope.launch{
   try{
    val value=withContext(Dispatchers.IO){
     check(vault().getString("uid",null)==owner)
     Book(this@HistoryActivity,owner).use{task(it)}
    }
    done(value)
   }catch(e:CancellationException){throw e}
    catch(e:Exception){toast("操作未完成，请核对空间、账号、文件或备份密码。已存档案不会被清空。")}
  }
 }
 private val csv=registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")){uri->
  val span=selected
  if(uri!=null && span!=null)job({book->
   val dates=book.dates().filter{it>=span.first && it<=span.second}.sorted()
   check(dates.isNotEmpty())
   checkNotNull(contentResolver.openOutputStream(uri,"wt")).bufferedWriter().use{w->
    w.write("\uFEFF"+Journal.csv(Journal.header)+"\r\n")
    dates.forEach{d->w.write(Journal.csv(Journal.row(d,book.read(d)))+"\r\n")}
   }
   dates.size
  }){toast("已导出 $it 天的汇总，缺失项留空")}
 }
 private val save=registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){if(it!=null)password(it,false)}
 private val load=registerForActivityResult(ActivityResultContracts.OpenDocument()){if(it!=null)password(it,true)}
 private fun password(uri:Uri,restore:Boolean){
  val layout=box().apply{setPadding(px(22),0,px(22),0)}
  fun input(name:String)=EditText(this).apply{hint=name;inputType=129;isSaveEnabled=false;layout.add(this)}
  val a=input("备份密码，至少 10 个字符")
  val b=if(restore)null else input("再输入一次")
  AlertDialog.Builder(this).setTitle(if(restore)"合并同一账号的备份" else "为完整备份设置密码")
   .setMessage(if(restore)"仅补入缺失记录，冲突时保留手机中的值。恢复仅写入本机档案。" else "备份包含全部日期与采样，不含登录凭证。请单独保管密码，遗忘后无法恢复。")
   .setView(layout).setNegativeButton("取消",null).setPositiveButton("继续"){_,_->
    if(a.length()<10 || (b!=null && a.text.toString()!=b.text.toString())){toast("密码长度不足或两次输入不一致");return@setPositiveButton}
    val pwd=a.text.toString().toCharArray()
    toast("处理中，请留在当前页")
    job({book->
     try{
      if(restore)checkNotNull(contentResolver.openInputStream(uri)).use{stream->
       book.atomic{Backup.load(stream,pwd,book.id){d,v->book.write(d,Journal.merge(v,book.read(d)))}}
      }else{
       val dates=book.dates()
       check(dates.isNotEmpty())
       book.atomic{checkNotNull(contentResolver.openOutputStream(uri,"wt")).use{Backup.save(it,pwd,book.id,dates,book::read)}}
      }
     }finally{pwd.fill(' ')}
    }){toast(if(restore)"备份已合并" else "完整备份已保存");refresh()}
   }.show()
 }
 override fun onSaveInstanceState(out:Bundle){
  out.putString("anchor",anchor.toString());out.putInt("mode",mode)
  out.putString("from",selected?.first?.toString());out.putString("to",selected?.second?.toString())
  super.onSaveInstanceState(out)
 }
 override fun onCreate(b:Bundle?){
  super.onCreate(b)
  owner=vault().getString("uid",null)?:run{finish();return}
  if(b!=null){anchor=LocalDate.parse(b.getString("anchor"));mode=b.getInt("mode");b.getString("from")?.let{selected=LocalDate.parse(it) to LocalDate.parse(b.getString("to"))}}
  val scroll=ScrollView(this).apply{setBackgroundColor(Color.rgb(244,247,243))}
  val root=box().apply{setPadding(px(18),px(22),px(18),px(40))}
  scroll.setOnApplyWindowInsetsListener{v,i->v.setPadding(0,i.systemWindowInsetTop,0,i.systemWindowInsetBottom);i}
  scroll.addView(root);setContentView(scroll)
  with(root){
   label("‹  返回同步首页",15).setOnClickListener{finish()}
   label("个人健康档案",29,true)
   header=label("正在打开加密档案…")
   val buttons=box(true);add(buttons)
   listOf("月","季度","年").forEachIndexed{i,s->buttons.action(s){mode=i;refresh()}}
   val nav=box(true);add(nav)
   nav.action("‹ 上一期"){anchor=maxOf(Journal.earliest,Journal.range(anchor,mode).first.minusDays(1));refresh()}
   nav.action("回到今天"){anchor=now;refresh()}
   nav.action("下一期 ›"){anchor=minOf(now,Journal.range(anchor,mode).second.plusDays(1));refresh()}
   range=label("",18,true)
   stats=label("",16).apply{background=rounded(pale);setPadding(px(16),px(14),px(16),px(14))}
   export=action("导出本期 CSV",true){
    val r=Journal.range(anchor,mode)
    selected=r.first to minOf(r.second,now)
    AlertDialog.Builder(this@HistoryActivity).setTitle("导出明文日汇总？").setMessage("包含睡眠、心率、步数、热量与压力。请选可信位置，避免共享目录。")
     .setPositiveButton("选择位置"){_,_->csv.launch("GPTHealth_${r.first}_${selected!!.second}.csv")}.setNegativeButton("取消",null).show()
   }
   val files=box(true);add(files)
   files.action("加密备份全部"){save.launch("GPTHealth_$now.gpth")}
   files.action("从备份恢复"){load.launch(arrayOf("*/*"))}
   action("设置起始日期并重新补录"){
    job({it.first()}){start->
     val d=minOf(start,now)
     val picker=android.app.DatePickerDialog(this@HistoryActivity,{_,year,month,day->
      val date=LocalDate.of(year,month+1,day)
      if(Journal.validStart(date,now)){
       AlertDialog.Builder(this@HistoryActivity).setTitle("从 $date 起补录？")
        .setMessage("按北京时间分批检查，每轮最多补录 6 天。已有档案会保留。")
        .setPositiveButton("开始"){_,_->restart(date)}.setNegativeButton("取消",null).show()
      }else toast("请选择今天或更早的日期")
     },d.year,d.monthValue-1,d.dayOfMonth)
     val zone=java.time.ZoneId.systemDefault()
     picker.datePicker.minDate=Journal.earliest.atStartOfDay(zone).toInstant().toEpochMilli()
     picker.datePicker.maxDate=now.atStartOfDay(zone).toInstant().toEpochMilli()
     picker.show()
    }
   }
   label("每日记录   ·   点开查看分期和压力",17,true)
   list=box();add(list)
  }
  refresh()
 }
 private fun restart(date:LocalDate){
  lifecycleScope.launch{
   try{
    withContext(Dispatchers.IO){guard.withLock{
     check(vault().getString("uid",null)==owner)
     Book(this@HistoryActivity,owner).use{it.restart(date)}
    }}
    plan();refresh();toast("已排队，返回首页查看进度")
   }catch(e:CancellationException){throw e}
    catch(e:Exception){toast("未能安排补录，请核对账号和日期")}
  }
 }
 private fun refresh(){
  val g=++generation
  val (a,b)=Journal.range(anchor,mode)
  val last=minOf(b,now)
  range.text="$a 至 $last";stats.text="正在汇总…";export.isEnabled=false;list.removeAllViews()
  job({book->
   val days=book.dates()
   val start=book.first()
   Triple(days,start to book.cursor(start),days.filter{it>=a && it<=last}.map{Journal.row(it,book.read(it))})
  }){(days,progress,rows)->
   val (start,next)=progress
   if(g!=generation)return@job
   header.text="补录起点  $start（北京时间）\n累计 ${days.size} 天有记录\n"+(if(days.isEmpty())"请回首页同步" else "最早 ${days.last()}    最近 ${days.first()}")+
    (if(Journal.window(next,now,start)!=null)"\n历史待检查起点  $next" else "")
   export.isEnabled=rows.isNotEmpty()
   fun avg(i:Int,unit:String):String{
    val values=rows.mapNotNull{it[i].toDoubleOrNull()}
    return if(values.isEmpty())"暂无" else Journal.fmt(values.average())+unit+"（${values.size}天）"
   }
   stats.text="有记录 ${rows.size} / ${ChronoUnit.DAYS.between(a,last)+1} 天\n平均主睡眠  ${avg(13," 分钟")}\n日均步数  ${avg(1," 步")}\n日均活动热量  ${avg(2," 千卡")}\n压力日汇总均值  ${avg(7,"")}\n缺失不计入均值，今天可能尚未完整。"
   if(rows.isEmpty())list.label("本期暂无记录")
   val sections=if(mode==0)rows.groupBy{r->LocalDate.parse(r[0]).let{d->d.minusDays((d.dayOfWeek.value-1).toLong()).toString()}}
    else rows.groupBy{it[0].take(7)}
   for((key,part) in sections){
    val mins=part.mapNotNull{it[13].toDoubleOrNull()}.average()
    val onFoot=part.mapNotNull{it[1].toDoubleOrNull()}.average()
    val caption=if(mode==0)"周段 "+part.last()[0].takeLast(5)+" 至 "+part.first()[0].takeLast(5) else key
    list.label(caption+"   ·   "+part.size+" 天",16,true)
    list.label("平均睡眠 "+(if(mins.isFinite())Journal.fmt(mins/60)+" 小时" else "暂无")+"    日均步数 "+Journal.fmt(onFoot).ifEmpty{"暂无"},14)
    for(r in part){
    fun at(i:Int,s:String="")=if(r[i].isBlank())"暂无" else r[i]+s
    val v=list.label(r[0]+"     ›\n"+at(13," 分钟睡眠")+"   ·   "+at(1," 步")+"   ·   压力 "+at(7))
    v.background=rounded(Color.WHITE);v.setPadding(px(14),px(12),px(14),px(12))
    v.setOnClickListener{
     val msg=(1 until r.size).filter{r[it].isNotBlank()}.joinToString("\n"){Journal.header[it]+"   "+r[it]}
     AlertDialog.Builder(this).setTitle(r[0]).setMessage(msg).setPositiveButton("关闭",null).show()
    }
   }
   }
  }
 }
}