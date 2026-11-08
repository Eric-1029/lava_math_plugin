// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.lavacrafter.plugin.api.PeerIdentity
import com.lavacrafter.plugin.api.PluginProtocol

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 48, 32, 24) }
        root.addView(TextView(this).apply { text = "Lava Math 计算插件\n界面与绘图由 lava_note 提供。"; textSize = 22f })
        root.addView(Button(this).apply {
            text = "打开宿主验证"
            setOnClickListener {
                runCatching {
                    PeerIdentity.requireTrustedPackage(this@MainActivity, PluginProtocol.HOST_PACKAGE)
                    startActivity(Intent().setComponent(ComponentName(PluginProtocol.HOST_PACKAGE,
                        "com.lavacrafter.notes.pluginpoc.MathPluginPocActivity")))
                }.onFailure { (root.getChildAt(0) as TextView).text = "请先安装可信的 lava_note Debug APK" }
            }
        })
        setContentView(root)
    }
}
