package com.example.group2mts.common

import android.app.Activity
import android.content.res.ColorStateList
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.group2mts.R

/** Colors the shared bottom navigation: the current tab dark, the others blue. */
object BottomNav {
    fun setActive(activity: Activity, activeId: Int) {
        val inactive = ContextCompat.getColor(activity, R.color.wave_blue)
        val active = ContextCompat.getColor(activity, R.color.on_background)
        listOf(R.id.navHome, R.id.navHistory, R.id.navShelf, R.id.navProfile).forEach { id ->
            val tab = activity.findViewById<ViewGroup>(id)
            val color = if (id == activeId) active else inactive
            (tab.getChildAt(0) as ImageView).imageTintList = ColorStateList.valueOf(color)
            (tab.getChildAt(1) as TextView).setTextColor(color)
        }
    }
}