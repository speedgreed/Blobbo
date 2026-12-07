package com.example.blobbo.overlay

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Point
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import com.example.blobbo.ui.XpTheme

/** Your favourite apps as a launcher grid. Tap to open, long-press to remove, "Add apps" to choose. */
class FavoritesWindow(
    context: Context,
    wm: WindowManager,
    screen: () -> Point,
    onShown: () -> Unit,
    onClosed: (UtilityWindow) -> Unit
) : UtilityWindow(context, wm, screen, "apps", "Favourite apps", "⭐", onShown, onClosed) {

    private class App(val pkg: String, val label: String)
    private class Row(val icon: ImageView, val name: TextView, val check: TextView)

    private val store = context.getSharedPreferences("blobbo_apps", Context.MODE_PRIVATE)
    private val pm = context.packageManager
    private val favs = ArrayList<String>()
    private var all: List<App> = emptyList()
    private lateinit var gridPage: LinearLayout
    private lateinit var grid: LinearLayout
    private lateinit var pickPage: LinearLayout
    private lateinit var adapter: BaseAdapter

    override fun createContent(): View {
        store.getString("list", "")?.split("|")?.filter { it.isNotEmpty() }?.let { favs.addAll(it) }

        grid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6f), dp(4f), dp(6f), dp(8f)) }
        gridPage = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(context).apply {
                setPadding(dp(4f), dp(5f), dp(4f), dp(5f))
                addView(XpTheme.textButton(context, "＋ Add or remove apps") { showPicker() })
            })
            addView(ScrollView(context).apply { addView(grid) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }

        adapter = object : BaseAdapter() {
            override fun getCount() = all.size
            override fun getItem(position: Int): Any = all[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row: LinearLayout
                val h: Row
                if (convertView == null) {
                    val icon = ImageView(context)
                    val name = TextView(context).apply { textSize = 14f; setTextColor(XpTheme.text); maxLines = 1 }
                    val check = TextView(context).apply { textSize = 16f; setTextColor(Color.parseColor("#2EAA2E")) }
                    row = LinearLayout(context).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(8f), dp(5f), dp(8f), dp(5f))
                        addView(icon, LinearLayout.LayoutParams(dp(34f), dp(34f)))
                        addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10f) })
                        addView(check)
                    }
                    h = Row(icon, name, check)
                    row.tag = h
                } else {
                    row = convertView as LinearLayout
                    h = row.tag as Row
                }
                val app = all[position]
                h.name.text = app.label
                h.icon.setImageDrawable(iconOf(app.pkg))
                h.check.text = if (app.pkg in favs) "✔" else ""
                return row
            }
        }
        val list = ListView(context).apply {
            adapter = this@FavoritesWindow.adapter
            setOnItemClickListener { _, _, position, _ ->
                val p = all[position].pkg
                if (p in favs) favs.remove(p) else favs.add(p)
                saveFavs()
                this@FavoritesWindow.adapter.notifyDataSetChanged()
            }
        }
        pickPage = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4f), dp(5f), dp(4f), dp(5f))
                addView(XpTheme.textButton(context, "✔ Done") { showGrid() })
                addView(TextView(context).apply { text = "  Tap apps to add or remove"; textSize = 12f; setTextColor(XpTheme.text) })
            })
            addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }

        buildGrid()
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(gridPage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(pickPage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    private fun iconOf(pkg: String): Drawable? = try { pm.getApplicationIcon(pkg) } catch (e: Exception) { null }

    private fun saveFavs() {
        store.edit().putString("list", favs.joinToString("|")).apply()
    }

    private fun loadAll() {
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        all = pm.queryIntentActivities(q, 0)
            .map { App(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.pkg != context.packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    private fun showPicker() {
        if (all.isEmpty()) loadAll()
        adapter.notifyDataSetChanged()
        gridPage.visibility = View.GONE
        pickPage.visibility = View.VISIBLE
    }

    private fun showGrid() {
        buildGrid()
        pickPage.visibility = View.GONE
        gridPage.visibility = View.VISIBLE
    }

    private fun buildGrid() {
        grid.removeAllViews()
        val shown = favs.filter { pm.getLaunchIntentForPackage(it) != null }
        if (shown.isEmpty()) {
            grid.addView(TextView(context).apply {
                text = "No favourites yet. Tap “Add or remove apps”."
                setTextColor(Color.parseColor("#6B6B6B"))
                setPadding(dp(8f), dp(12f), dp(8f), 0)
            })
            return
        }
        for (chunk in shown.chunked(COLUMNS)) {
            val line = LinearLayout(context)
            for (pkg in chunk) line.addView(cell(pkg), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            repeat(COLUMNS - chunk.size) { line.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }
            grid.addView(line)
        }
    }

    private fun cell(pkg: String): View {
        val label = try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (e: Exception) { pkg }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(2f), dp(8f), dp(2f), dp(6f))
            addView(ImageView(context).apply { setImageDrawable(iconOf(pkg)) }, LinearLayout.LayoutParams(dp(46f), dp(46f)))
            addView(TextView(context).apply {
                text = label
                textSize = 11f
                maxLines = 1
                gravity = Gravity.CENTER
                setTextColor(XpTheme.text)
            })
            setOnClickListener { launch(pkg) }
            setOnLongClickListener {
                favs.remove(pkg)
                saveFavs()
                buildGrid()
                toast("Removed $label")
                true
            }
        }
    }

    private fun launch(pkg: String) {
        val i = pm.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (i != null) context.startActivity(i)
        } catch (e: Exception) {
            toast("Couldn't open that app")
        }
    }

    override fun onBack(): Boolean {
        if (pickPage.visibility != View.VISIBLE) return false
        showGrid()
        return true
    }

    private companion object {
        const val COLUMNS = 3
    }
}
