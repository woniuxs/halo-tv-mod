package app.orchard.tv.system

import app.orchard.tv.ui.components.HaloSettingsMaterial
import android.app.Dialog
import android.content.*
import android.content.pm.*
import android.os.*
import android.view.*
import android.widget.*
import app.orchard.tv.R
import app.orchard.tv.apps.LauncherActivity
import java.util.concurrent.*

/** Secondary menus shared by the Compose and native launchers. */
internal class LauncherChoices(c:Context, title:String, detail:String) :
    Dialog(c,android.R.style.Theme_Translucent_NoTitleBar_Fullscreen) {
    companion object {
        private val worker by lazy { ThreadPoolExecutor(0,1,12,TimeUnit.SECONDS,LinkedBlockingQueue<Runnable>()) }
    }
    override fun onStop(){generation++;super.onStop()}
    private val main=Handler(Looper.getMainLooper())
    private val unit=minOf(c.resources.displayMetrics.widthPixels/960f,c.resources.displayMetrics.heightPixels/540f)
    private fun px(n:Int)=(unit*n+.5f).toInt()
    private val rows=HaloSettingsMaterial.OptionColumn(c,unit)
    private fun label(s:String,size:Int)=TextView(context).apply {
        text=s;setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,px(size).toFloat())
        gravity=Gravity.CENTER;setTextColor(0xff243650.toInt());maxLines=2
        ellipsize=android.text.TextUtils.TruncateAt.END
    }
    private val hint=label(detail,14).apply { setTextColor(HaloSettingsMaterial.hintInk) }
    init {
        val panel=LinearLayout(c).apply{
            orientation=LinearLayout.VERTICAL
            setBackgroundDrawable(HaloSettingsMaterial.panel(HaloSettingsMaterial.panelRadius * unit))
            setPadding(px(24),px(21),px(24),px(21))
            addView(label(title,20).apply { setTextColor(HaloSettingsMaterial.ink) },-1,-2)
            addView(hint,-1,px(49))
            addView(ScrollView(c).apply{isVerticalScrollBarEnabled=false;addView(rows,-1,-2)},LinearLayout.LayoutParams(-1,-2,1f))
        }
        val root=FrameLayout(c).apply {
            setBackgroundColor(0x70122235)
            setPadding(0,px(42),0,px(42))
            addView(panel,FrameLayout.LayoutParams(px(550),-2,Gravity.CENTER))
        }
        setContentView(root)
        setCanceledOnTouchOutside(false)
        window?.decorView?.systemUiVisibility=View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
    }
    private fun add(text:String,action:()->Unit):TextView {
        val view=label(text,15).apply {
            isFocusable=true
            HaloSettingsMaterial.styleOption(this,unit)
            setOnClickListener{if(isShowing)action()}
        }
        rows.addView(view,LinearLayout.LayoutParams(-1,-2))
        return view
    }
    /** Never launch from a stale scan after Back, activity loss, or a second press. */
    fun <T> scan(task:()->T,ready:(T)->Unit){
        val ticket=++generation
        worker.execute{
            val result=runCatching(task)
            main.post{
                if(!isShowing || ticket!=generation)return@post
                result.onSuccess(ready).onFailure{options(R.string.recover_error,emptyList())}
            }
        }
    }
    private var generation=0
    fun options(message:Int,items:List<Pair<String,()->Unit>>){
        hint.setText(message)
        rows.removeAllViews()
        add(context.getString(android.R.string.cancel)){dismiss()}.requestFocus()
        for((name,action) in items)add(name,action)
    }
}

/** Do not add every installed package to Home. Only explicitly restored MAIN entries
 * are saved, and they must still qualify after an app update. */
internal object AppRecovery {
    private const val FILE="recovered_launchers"
    private fun prefs(c:Context)=c.getSharedPreferences(FILE,Context.MODE_PRIVATE)
    private val categories=listOf(LauncherActivity.LEANBACK,Intent.CATEGORY_LAUNCHER,
        "android.intent.category.APPSTORE_LAUNCHER",Intent.CATEGORY_INFO)
    fun candidate(c:Context,r:ResolveInfo):LauncherActivity? {
        val a=r.activityInfo ?: return null
        val app=a.applicationInfo ?: return null
        if(a.packageName==c.packageName || a.packageName.isNullOrBlank() || a.name.isNullOrBlank() ||
            !app.enabled || !a.enabled || !a.exported || (!a.permission.isNullOrEmpty() &&
                c.checkCallingOrSelfPermission(a.permission)!=PackageManager.PERMISSION_GRANTED)) return null
        val f=r.filter ?: return null
        if(!f.hasAction(Intent.ACTION_MAIN) || f.hasCategory(Intent.CATEGORY_HOME))return null
        val cat=categories.firstOrNull{f.hasCategory(it)}
        val system=app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)!=0
        // Generic MAIN is permitted only for user apps with no special role.
        if(cat==null && (system || f.countCategories() > (if(f.hasCategory(Intent.CATEGORY_DEFAULT))1 else 0)))return null
        return LauncherActivity(a,cat)
    }
    private fun discover(c:Context,pkg:String?=null):List<LauncherActivity> {
        val hits=c.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).apply{if(pkg!=null)setPackage(pkg)},PackageManager.GET_RESOLVED_FILTER)
        return hits.mapNotNull { candidate(c,it) }.sortedBy { a->a.category?.let{categories.indexOf(it)} ?: categories.size }
    }
    private fun LauncherActivity.id()=ComponentName(info.packageName,info.name).flattenToString()
    fun supplement(c:Context,found:MutableMap<String,LauncherActivity>){
        for((pkg,component) in prefs(c).all){
            if(found.containsKey(pkg) || component !is String)continue
            val item=runCatching{discover(c,pkg).firstOrNull{it.id()==component}}.getOrNull() ?: continue
            found[pkg]=item
        }
    }
    fun open(c:Context,known:Set<String>,hidden:Map<String,String>,allowed:()->Boolean,restore:(String)->Unit,reload:()->Unit){
        if(!allowed())return
        val dialog=LauncherChoices(c,c.getString(R.string.recover_apps),c.getString(R.string.recover_busy))
        dialog.show()
        dialog.scan({
            discover(c).distinctBy{it.info.packageName}.filter{it.info.packageName !in known && it.info.packageName !in hidden}
                .map { entry->
                    val title=runCatching{entry.info.loadLabel(c.packageManager).toString()}.getOrDefault(entry.info.packageName)
                    entry to title
                }
        }){found->
            val options=mutableListOf<Pair<String,()->Unit>>()
            for((entry,title) in found){
                val pkg=entry.info.packageName
                options.add(("$title   ·   "+c.getString(R.string.recover_add)+"\n"+pkg) to {
                    if(allowed()){
                        dialog.options(R.string.recover_busy,emptyList())
                        dialog.scan({discover(c,pkg).any { it.id()==entry.id() }}){valid->
                            if(valid && allowed()){
                                prefs(c).edit().putString(pkg,entry.id()).apply()
                                dialog.dismiss()
                                reload()
                            } else dialog.options(R.string.recover_error,emptyList())
                        }
                    }
                })
            }
            for((key,name) in hidden) options.add((name+"   ·   "+c.getString(R.string.recover_show)) to {
                if(allowed()){dialog.dismiss();restore(key)}
            })
            dialog.options(if(options.isEmpty()) R.string.recover_none else R.string.recover_hint,options)
        }
    }
}
