package com.nova.care

import android.os.Bundle
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.Canvas
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import android.content.Context

class MainActivity : AppCompatActivity() {
    private val bg=Color.rgb(5,11,25); private val panel=Color.rgb(15,27,49)
    private val cyan=Color.rgb(42,220,232); private val blue=Color.rgb(76,111,255)
    private val purple=Color.rgb(153,101,255); private val orange=Color.rgb(255,174,76)
    private val red=Color.rgb(255,92,116); private val white=Color.rgb(244,249,255); private val muted=Color.rgb(142,162,190)
    private val io=Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("nova",Context.MODE_PRIVATE) }
    private var host="192.168.4.1"; private var wearing=false; private var connected=false
    private var bpm=0; private var signal="--"; private var lastEvent="هنوز رویدادی ثبت نشده"
    private val samples= mutableListOf<Float>()
    private lateinit var body: LinearLayout; private lateinit var topStatus: TextView
    private lateinit var hostInput: EditText
    private val ledNames= arrayOf("چراغ اتاق","چراغ خواب","چراغ راهرو")
    private val ledStates= booleanArrayOf(false,false,false)
    private val medList= mutableListOf<JSONObject>()
    private var page="home"
    private var autoTimeSyncSent=false
    private var pollRunnable: Runnable?=null
    private val handler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState)
        loadLocal()
        host=prefs.getString("host","192.168.4.1") ?: "192.168.4.1"
        buildShell(); showHome(); poll()
        pollRunnable=object:Runnable{override fun run(){refresh();handler.postDelayed(this,2500)}}; handler.postDelayed(pollRunnable!!,2500)
    }
    private fun buildShell(){
        val outer=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(bg)}
        val header=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(17),dp(20),dp(14))
            background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(Color.rgb(13,31,61),bg)).apply{cornerRadii=floatArrayOf(0f,0f,dp(25).toFloat(),dp(25).toFloat(),dp(25).toFloat(),dp(25).toFloat(),0f,0f)}
        }
        val brand=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        val mark=TextView(this).apply{text="N";textSize=22f;gravity=Gravity.CENTER;setTextColor(bg);setTypeface(null,1);background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(cyan,blue)).apply{cornerRadius=dp(15).toFloat()};layoutParams=LinearLayout.LayoutParams(dp(45),dp(45))}
        brand.addView(mark)
        val names=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(12),0,0,0)}
        names.addView(txt("NOVA CARE",21,white,true));names.addView(txt("INTELLIGENT HEALTH • HOME",9,cyan,true))
        brand.addView(names,LinearLayout.LayoutParams(0,-2,1f))
        brand.addView(txt("● LIVE",10,cyan,true).apply{background=rounded(Color.rgb(16,68,78),18);setPadding(dp(10),dp(7),dp(10),dp(7))})
        header.addView(brand)
        topStatus=txt("◌  در حال اتصال به NOVA",11,muted).apply{setPadding(0,dp(12),0,0)}
        header.addView(topStatus);outer.addView(header)
        val scroll=ScrollView(this).apply{clipToPadding=false}
        body=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(17),dp(16),dp(22))}
        scroll.addView(body);outer.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        val nav=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;setPadding(dp(7),dp(8),dp(7),dp(8));background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(Color.rgb(17,30,53),Color.rgb(8,17,34))).apply{cornerRadius=dp(22).toFloat();setStroke(dp(1),Color.rgb(37,56,88))};elevation=dp(12).toFloat()}
        val navItems=listOf("⌂" to "خانه","♡" to "قلب","✚" to "دارو","⌘" to "خانه‌هوشمند","⚙" to "تنظیمات")
        navItems.forEachIndexed{idx,item->
            val b=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER;setPadding(2,dp(5),2,dp(5));setOnClickListener{when(idx){0->showHome();1->showHeart();2->showMeds();3->showDevices();4->showSettings()}}}
            b.addView(txt(item.first,19,if(idx==0)cyan else muted,true).apply{gravity=Gravity.CENTER})
            b.addView(txt(item.second,9,if(idx==0)white else muted,idx==0).apply{gravity=Gravity.CENTER})
            nav.addView(b,LinearLayout.LayoutParams(0,-2,1f))
        }
        val navWrap=LinearLayout(this).apply{setPadding(dp(12),dp(4),dp(12),dp(8));setBackgroundColor(bg);addView(nav,LinearLayout.LayoutParams(-1,-2))}
        outer.addView(navWrap);setContentView(outer)
    }
    private fun txt(s:String,size:Int,color:Int,bold:Boolean=false)=TextView(this).apply{text=s;textSize=size.toFloat();setTextColor(color);if(bold)setTypeface(null,1);setPadding(dp(2),dp(4),dp(2),dp(4))}
    private fun rounded(color:Int,r:Int)=GradientDrawable().apply{setColor(color);cornerRadius=dp(r).toFloat()}
    private fun gradient(a:Int,b:Int,r:Int=20)=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(a,b)).apply{cornerRadius=dp(r).toFloat()}
    private fun card():LinearLayout{
        val shape=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(Color.rgb(21,37,66),Color.rgb(12,23,44))).apply{cornerRadius=dp(22).toFloat();setStroke(dp(1),Color.rgb(37,58,91))}
        return LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(14),dp(16),dp(14));background=shape;elevation=dp(5).toFloat();val lp=LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(13);layoutParams=lp}
    }
    private fun dp(v:Int)= (v*resources.displayMetrics.density).toInt()
    private fun section(title:String){body.addView(txt(title,18,white,true).apply{setPadding(dp(3),dp(5),dp(3),dp(12))})}
    private fun addCard(vararg views:View){val c=card();views.forEach{c.addView(it)};body.addView(c)}
    private fun button(label:String, action:()->Unit):MaterialButton=MaterialButton(this).apply{text=label;cornerRadius=dp(17);setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(37,190,211)));setTextColor(Color.rgb(4,17,34));textSize=13f;letterSpacing=.02f;elevation=dp(7).toFloat();insetTop=dp(5);insetBottom=dp(5);setOnClickListener{animate().scaleX(.97f).scaleY(.97f).setDuration(75).withEndAction{animate().scaleX(1f).scaleY(1f).setDuration(90).start();action()}.start()}}
    private fun edit(hint:String,value:String=""):EditText=EditText(this).apply{this.hint=hint;setText(value);setTextColor(white);setHintTextColor(muted);setSingleLine(true);setPadding(12,5,12,5)}
    private fun clear(){body.removeAllViews()}
    private fun showHome(){page="home";clear()
        section("نمای کلی سامانه  /  OVERVIEW")
        val hero=card().apply{background=gradient(Color.rgb(22,76,112),Color.rgb(25,37,91),24);setPadding(dp(19),dp(17),dp(19),dp(18))}
        hero.addView(txt("NOVA INTELLIGENCE",10,Color.rgb(171,238,255),true))
        hero.addView(txt(if(connected)"همه‌چیز تحت کنترله" else "در انتظار اتصال دستگاه",22,white,true))
        hero.addView(txt(if(connected)"اتصال امن برقرار است • $host" else "برای شروع، به شبکه NOVA-CARE متصل شو",11,Color.rgb(208,225,255)))
        val statusRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        statusRow.addView(txt(if(connected)"● ONLINE" else "○ OFFLINE",10,if(connected)cyan else orange,true),LinearLayout.LayoutParams(0,-2,1f))
        statusRow.addView(button("همگام‌سازی ساعت"){syncTime()});hero.addView(statusRow);body.addView(hero)
        section("شاخص‌های زنده")
        val metrics=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
        fun metric(title:String,value:String,unit:String,accent:Int):LinearLayout{
            val c=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(13),dp(13),dp(10),dp(13));background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(Color.rgb(24,39,68),Color.rgb(13,24,46))).apply{cornerRadius=dp(19).toFloat();setStroke(dp(1),Color.rgb(39,59,91))};elevation=dp(4).toFloat()}
            c.addView(txt(title,10,muted,true));c.addView(txt(value,27,white,true));c.addView(txt(unit,10,accent,true));return c
        }
        metrics.addView(metric("ضربان قلب",if(bpm>0)"$bpm" else "--","BPM  •  MAX30102",cyan),LinearLayout.LayoutParams(0,-2,1f).apply{rightMargin=dp(6)})
        metrics.addView(metric("وضعیت سنسور",if(wearing)"فعال" else "آماده","WEARABLE STATUS",if(wearing)cyan else orange),LinearLayout.LayoutParams(0,-2,1f).apply{leftMargin=dp(6)});body.addView(metrics)
        section("مرکز هشدار")
        val alert=card().apply{background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,intArrayOf(if(connected)Color.rgb(14,62,69) else Color.rgb(78,48,30),Color.rgb(17,29,51))).apply{cornerRadius=dp(20).toFloat();setStroke(dp(1),if(connected)Color.rgb(37,130,135) else Color.rgb(139,91,48))}}
        alert.addView(txt(if(connected)"✓  ارتباط دستگاه برقرار است" else "⚠  دستگاه در دسترس نیست",14,if(connected)cyan else orange,true))
        alert.addView(txt(if(connected)"آخرین رویداد: $lastEvent" else "شبکه Wi-Fi و آدرس دستگاه را بررسی کن.",11,muted));body.addView(alert)
        section("آخرین وضعیت")
        addCard(txt("داروهای برنامه‌ریزی‌شده",11,muted),txt("${medList.size} برنامه ثبت‌شده",19,white,true),txt("آخرین رویداد: $lastEvent",11,muted))
        section("دسترسی سریع")
        addCard(button("♡   پایش قلب و نمودارها"){showHeart()},button("✚   مدیریت برنامه دارویی"){showMeds()},button("⌘   کنترل خانه هوشمند"){showDevices()},button("⚙   تنظیمات اتصال"){showSettings()})
    }
    private fun showHeart(){page="heart";clear();section("مرکز پایش قلب  /  HEART MONITOR")
        val hero=card().apply{background=gradient(Color.rgb(31,46,91),Color.rgb(16,29,55),24)}
        hero.addView(txt("LIVE HEART RATE",10,cyan,true));hero.addView(txt(if(bpm>0)"$bpm  BPM" else "--  BPM",39,white,true))
        hero.addView(txt("سیگنال: $signal",12,muted));hero.addView(txt(if(wearing)"● سنسور روی دست و در حال پایش" else "○ سنسور خارج از دست یا غیرفعال",11,if(wearing)cyan else orange,true));body.addView(hero)
        section("روند ضربان")
        val graph=HeartGraph(this,samples);graph.background=rounded(Color.rgb(13,24,45),22);graph.elevation=dp(5).toFloat()
        body.addView(graph,LinearLayout.LayoutParams(-1,dp(245)).apply{bottomMargin=dp(14)})
        addCard(txt("تحلیل داده",13,white,true),txt("تعداد نمونه‌های ثبت‌شده: ${samples.size}",12,muted),txt("نمودار بر اساس نمونه‌های دریافتی از MAX30102 رسم می‌شود. این اطلاعات برای تشخیص پزشکی معتبر نیست.",11,orange))
        addCard(button(if(wearing)"غیرفعال کردن پایش" else "فعال کردن پایش"){wearing=!wearing;post("/wear",JSONObject().put("wearing",wearing));showHeart()})
    }
    private fun showMeds(){page="meds";clear();section("مدیریت دارو")
        addCard(txt("برنامه‌های دارویی روی ESP32 ذخیره می‌شوند.",12,muted),button("＋ افزودن برنامه دارویی"){addMedDialog()})
        medList.forEach{m->
            val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
            val label=txt("${m.optString("name")}  •  %02d:%02d".format(m.optInt("hour"),m.optInt("minute")),15,white,true)
            row.addView(label,LinearLayout.LayoutParams(0,-2,1f))
            val del=TextView(this).apply{text="حذف";setTextColor(cyan);setPadding(8,8,8,8);setOnClickListener{post("/medications/delete",JSONObject().put("id",m.optInt("id")));refreshMeds()}}
            row.addView(del);addCard(row,txt("تکرار: ${m.optInt("intervalMin")} دقیقه • وضعیت: "+if(m.optBoolean("enabled"))"فعال" else "غیرفعال",11,muted))
        }
        addCard(txt("تحویل دارو فقط با پالس حسگر تأیید اولیه می‌شود؛ این پالس اثبات‌کننده دوز صحیح نیست.",11,Color.YELLOW))
    }
    private fun addMedDialog(){
        val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(20,5,20,5)}
        val name=edit("نام دارو");val time=edit("ساعت HH:mm","08:00");val interval=edit("فاصله تکرار به دقیقه (۰ فقط یک نوبت)","1440")
        box.addView(name);box.addView(time);box.addView(interval)
        android.app.AlertDialog.Builder(this).setTitle("برنامه جدید دارو").setView(box).setNegativeButton("انصراف",null).setPositiveButton("ذخیره"){_,_->
            val parts=time.text.toString().split(":");val mins=interval.text.toString().toIntOrNull()
            if(name.text.isNullOrBlank()||parts.size!=2||parts.any{it.toIntOrNull()==null}||mins==null||mins<0){toast("اطلاعات نامعتبر است");return@setPositiveButton}
            val h=parts[0].toInt();val m=parts[1].toInt()
            if(h !in 0..23||m !in 0..59){toast("ساعت نامعتبر است");return@setPositiveButton}
            post("/medications",JSONObject().put("name",name.text.toString()).put("hour",h).put("minute",m).put("intervalMin",mins).put("maxRunSec",5).put("enabled",true))
            handler.postDelayed({refreshMeds()},600)
        }.show()
    }
    private fun showDevices(){page="devices";clear();section("خانه هوشمند")
        ledNames.forEachIndexed{i,n->
            val line=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
            val label=txt(n,16,white,true);line.addView(label,LinearLayout.LayoutParams(0,-2,1f))
            val sw=Switch(this).apply{isChecked=ledStates[i];setOnCheckedChangeListener{_,v->ledStates[i]=v;sendLeds()}}
            line.addView(sw)
            val rename=TextView(this).apply{text="✎";textSize=20f;setTextColor(cyan);setPadding(10,8,10,8);setOnClickListener{val e=edit("نام وسیله",ledNames[i]);android.app.AlertDialog.Builder(this@MainActivity).setTitle("تغییر نام وسیله").setView(e).setNegativeButton("لغو",null).setPositiveButton("ذخیره"){_,_->ledNames[i]=e.text.toString().ifBlank{ledNames[i]};saveLedNames();sendLeds();showDevices()}.show()}}
            line.addView(rename);addCard(line)
        }
        addCard(txt("نام‌ها در گوشی ذخیره می‌شوند و وضعیت روشن/خاموش روی ESP32 اعمال می‌شود.",11,muted))
    }
    private fun showSettings(){page="settings";clear();section("تنظیمات")
        addCard(txt("اتصال به دستگاه",14,white,true),txt("ابتدا در تنظیمات Wi-Fi گوشی به شبکه NOVA-CARE وصل شو. اندروید اجازه اتصال بی‌صدای برنامه به شبکه را نمی‌دهد.",12,muted))
        hostInput=edit("IP دستگاه",host);addCard(hostInput,button("ذخیره IP و اتصال"){host=hostInput.text.toString().trim();prefs.edit().putString("host",host).apply();refresh()})
        addCard(txt("شبکه Wi-Fi دستگاه: NOVA-CARE",13,white),txt("رمز پیش‌فرض: nova12345",12,muted),txt("آدرس پیش‌فرض: 192.168.4.1",12,muted),button("همگام‌سازی ساعت گوشی با ESP32"){syncTime()})
        addCard(txt("نام وسایل خانه",14,white,true),button("مدیریت نام سه LED"){showDevices()})
        addCard(txt("درباره NOVA Care",14,white,true),txt("نسخه 2.0 • نمونه اولیه آزمایشگاهی • MAX30102 و کنترل‌کننده ESP32-S3",11,muted))
    }
    private fun saveLedNames(){prefs.edit().putString("ledNames",JSONArray(ledNames.toList()).toString()).apply()}
    private fun loadLocal(){val s=prefs.getString("ledNames",null);if(s!=null)try{val a=JSONArray(s);for(i in 0..2)ledNames[i]=a.optString(i,ledNames[i])}catch(_:Exception){}}
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    private fun url(path:String)= "http://$host$path"
    private fun req(path:String,body:JSONObject?=null,method:String="GET",done:(String?)->Unit){
        val target=url(path);io.execute{var result:String?=null;try{
            val c=(URL(target).openConnection() as HttpURLConnection).apply{requestMethod=method;connectTimeout=2500;readTimeout=2500}
            if(body!=null){c.doOutput=true;c.setRequestProperty("Content-Type","application/json");c.outputStream.use{it.write(body.toString().toByteArray())}}
            result=c.inputStream.bufferedReader().use{it.readText()};c.disconnect()
        }catch(_:Exception){};runOnUiThread{done(result)}}
    }
    private fun post(path:String,body:JSONObject){req(path,body,"POST"){if(it==null)toast("ارسال فرمان ناموفق بود؛ اتصال Wi-Fi را بررسی کن")}}
    private fun poll(){refresh();refreshMeds()}
    private fun refresh(){
        req("/status"){raw->
            connected=raw!=null
            if(raw!=null)try{val j=JSONObject(raw); if(!j.optBoolean("timeValid") && !autoTimeSyncSent){autoTimeSyncSent=true; syncTime()}; bpm=j.optInt("bpm");signal=j.optString("signal","نامشخص");wearing=j.optBoolean("wearing",wearing);lastEvent=j.optString("lastEvent",lastEvent)
                if(bpm>0){samples.add(bpm.toFloat());if(samples.size>60)samples.removeAt(0)}
                for(i in 0..2){val lo=j.optJSONArray("leds")?.optJSONObject(i);ledStates[i]=lo?.optBoolean("on",false)?:ledStates[i];if(lo!=null && lo.has("name"))ledNames[i]=lo.optString("name",ledNames[i])}
            }catch(_:Exception){}
            topStatus.text=if(connected)"● متصل • $host" else "○ قطع اتصال • در انتظار NOVA-CARE"
            if(page=="home")showHome() else if(page=="heart")showHeart()
        }
    }
    private fun refreshMeds(){req("/medications"){raw->if(raw!=null)try{medList.clear();val a=JSONObject(raw).optJSONArray("items")?:JSONArray();for(i in 0 until a.length())medList.add(a.getJSONObject(i));if(page=="meds")showMeds()}catch(_:Exception){}}}
    private fun sendLeds(){val a=JSONArray();for(i in 0..2)a.put(JSONObject().put("id",i).put("on",ledStates[i]).put("name",ledNames[i]));post("/leds",JSONObject().put("items",a))}
    private fun syncTime(){val epoch=System.currentTimeMillis()/1000L;val offset=java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis())/60000
        post("/time",JSONObject().put("epoch",epoch).put("tzOffsetMin",offset));toast("ارسال ساعت انجام شد")}
    override fun onResume(){super.onResume();loadLocal();handler.postDelayed({refresh()},500)}
    override fun onDestroy(){pollRunnable?.let{handler.removeCallbacks(it)};handler.removeCallbacksAndMessages(null);super.onDestroy();io.shutdown()}
    inner class HeartGraph(ctx:android.content.Context,val data:List<Float>):View(ctx){
        private val p=Paint(3)
        override fun onDraw(c:Canvas){super.onDraw(c)
            val left=dp(18).toFloat();val top=dp(20).toFloat();val w=width-dp(36).toFloat();val h=height-dp(48).toFloat()
            p.color=Color.rgb(39,57,88);p.strokeWidth=dp(1).toFloat()
            for(i in 0..4)c.drawLine(left,top+h*i/4,left+w,top+h*i/4,p)
            for(i in 0..5)c.drawLine(left+w*i/5,top,left+w*i/5,top+h,p)
            if(data.size<2){p.color=muted;p.textSize=dp(12).toFloat();c.drawText("در انتظار دریافت نمونه‌های ضربان...",left,top+h/2,p);return}
            val min=(data.minOrNull()?:50f)-8;val max=(data.maxOrNull()?:120f)+8;val range=(max-min).coerceAtLeast(1f)
            val path=android.graphics.Path();val fill=android.graphics.Path()
            data.forEachIndexed{i,v->val x=left+w*i/(data.size-1);val y=top+h-(v-min)/range*h;if(i==0){path.moveTo(x,y);fill.moveTo(x,top+h);fill.lineTo(x,y)}else{path.lineTo(x,y);fill.lineTo(x,y)}}
            fill.lineTo(left+w,top+h);fill.close();p.style=Paint.Style.FILL
            p.shader=android.graphics.LinearGradient(0f,top,0f,top+h,Color.argb(95,42,220,232),Color.argb(0,42,220,232),android.graphics.Shader.TileMode.CLAMP);c.drawPath(fill,p);p.shader=null
            p.color=cyan;p.strokeWidth=dp(3).toFloat();p.style=Paint.Style.STROKE;p.strokeCap=Paint.Cap.ROUND;p.strokeJoin=Paint.Join.ROUND;c.drawPath(path,p)
            val y=top+h-(data.last()-min)/range*h;p.style=Paint.Style.FILL;p.color=white;c.drawCircle(left+w,y,dp(5).toFloat(),p);p.color=cyan;c.drawCircle(left+w,y,dp(3).toFloat(),p);p.style=Paint.Style.FILL
        }
    }
}
