package com.example.group2mts.common

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.example.group2mts.R

/** The "Remove this drink?" confirmation, styled like the logout dialog. */
object RemoveBeverageDialog {
    fun show(
        activity: Activity,
        name: String,
        message: String? = null,
        onConfirm: () -> Unit
    ) {
        val dialog = Dialog(activity)
        val v = activity.layoutInflater.inflate(R.layout.dialog_remove_beverage, null)
        dialog.setContentView(v)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (activity.resources.displayMetrics.widthPixels * 0.86).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        v.findViewById<TextView>(R.id.tvRemoveTitle).text = "Remove $name?"
        if (message != null) v.findViewById<TextView>(R.id.tvRemoveMessage).text = message
        v.findViewById<View>(R.id.btnRemoveNo).setOnClickListener { dialog.dismiss() }
        v.findViewById<View>(R.id.btnRemoveYes).setOnClickListener {
            dialog.dismiss()
            onConfirm()
        }
        dialog.show()
    }
}