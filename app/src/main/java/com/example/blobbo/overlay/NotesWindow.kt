package com.example.blobbo.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.Point
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.blobbo.ui.XpTheme
import org.json.JSONArray
import org.json.JSONObject

/** Simple notes: a list, and an editor that saves as you type. Kept on the phone only. */
class NotesWindow(
    context: Context,
    wm: WindowManager,
    screen: () -> Point,
    onShown: () -> Unit,
    onClosed: (UtilityWindow) -> Unit
) : UtilityWindow(context, wm, screen, "notes", "Notes", "📝", onShown, onClosed) {

    private class Note(val id: Long, var text: String)

    private val store = context.getSharedPreferences("blobbo_notes", Context.MODE_PRIVATE)
    private val notes = ArrayList<Note>()
    private var editing: Note? = null
    private lateinit var listPage: LinearLayout
    private lateinit var rows: LinearLayout
    private lateinit var editPage: LinearLayout
    private lateinit var editor: EditText

    override fun createContent(): View {
        load()

        rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6f), dp(2f), dp(6f), dp(6f)) }
        val head = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(5f), dp(4f), dp(5f))
            addView(XpTheme.textButton(context, "＋ New note") { newNote() })
        }
        listPage = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(head)
            addView(ScrollView(context).apply { addView(rows) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }

        editor = EditText(context).apply {
            gravity = Gravity.TOP or Gravity.START
            textSize = 15f
            setTextColor(XpTheme.text)
            background = XpTheme.fieldBackground(context)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
            setOnFocusChangeListener { v, has -> if (has) showKeyboard(v) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    editing?.text = s?.toString() ?: ""
                    save()
                }
            })
        }
        val editHead = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(5f), dp(4f), dp(5f))
            addView(XpTheme.textButton(context, "◀ Notes") { finishEdit() })
            addView(XpTheme.textButton(context, "🗑 Delete") { deleteCurrent() })
        }
        editPage = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(editHead)
            addView(editor, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { setMargins(dp(6f), 0, dp(6f), dp(6f)) })
        }

        refreshList()
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(listPage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(editPage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    private fun load() {
        notes.clear()
        try {
            val arr = JSONArray(store.getString("data", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                notes.add(Note(o.getLong("id"), o.getString("text")))
            }
        } catch (e: Exception) { }
    }

    private fun save() {
        val arr = JSONArray()
        for (n in notes) arr.put(JSONObject().put("id", n.id).put("text", n.text))
        store.edit().putString("data", arr.toString()).apply()
    }

    private fun refreshList() {
        rows.removeAllViews()
        if (notes.isEmpty()) {
            rows.addView(TextView(context).apply {
                text = "No notes yet. Tap “New note”."
                setTextColor(Color.parseColor("#6B6B6B"))
                setPadding(dp(8f), dp(12f), dp(8f), 0)
            })
            return
        }
        for (n in notes.sortedByDescending { it.id }) {
            val first = n.text.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: "(empty)"
            rows.addView(TextView(context).apply {
                text = first
                maxLines = 2
                textSize = 14f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(XpTheme.text)
                background = XpTheme.fieldBackground(context)
                setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
                setOnClickListener { edit(n) }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(5f) })
        }
    }

    private fun newNote() {
        val n = Note(System.currentTimeMillis(), "")
        notes.add(n)
        edit(n)
    }

    private fun edit(n: Note) {
        editing = n
        editor.setText(n.text)
        editor.setSelection(editor.text.length)
        listPage.visibility = View.GONE
        editPage.visibility = View.VISIBLE
        editor.requestFocus()
    }

    private fun finishEdit() {
        val n = editing
        hideKeyboard(editor)
        editing = null
        if (n != null && n.text.isBlank()) notes.remove(n)
        save()
        refreshList()
        editPage.visibility = View.GONE
        listPage.visibility = View.VISIBLE
    }

    private fun deleteCurrent() {
        editing?.let { notes.remove(it) }
        editing = null
        finishEdit()
    }

    override fun onBack(): Boolean {
        if (editing == null) return false
        finishEdit()
        return true
    }
}
