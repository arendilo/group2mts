package com.example.group2mts.drink

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import com.example.group2mts.R

/** Asks for the name of a new drink type, in the same style as the other dialogs. */
object NewTypeDialog {
    fun show(activity: Activity, onAdded: (String) -> Unit) {
        val dialog = Dialog(activity)
        val v = activity.layoutInflater.inflate(R.layout.dialog_new_type, null)
        dialog.setContentView(v)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (activity.resources.displayMetrics.widthPixels * 0.86).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
        val et = v.findViewById<EditText>(R.id.etNewType)
        fun submit() {
            val name = BeverageTypes.normalize(et.text.toString())
            if (et.text.isNullOrBlank()) {
                et.error = "Give the type a name"
                return
            }
            dialog.dismiss()
            onAdded(name)
        }
        v.findViewById<View>(R.id.btnTypeCancel).setOnClickListener { dialog.dismiss() }
        v.findViewById<View>(R.id.btnTypeAdd).setOnClickListener { submit() }
        et.setOnEditorActionListener { _, _, _ -> submit(); true }
        dialog.show()
    }
}