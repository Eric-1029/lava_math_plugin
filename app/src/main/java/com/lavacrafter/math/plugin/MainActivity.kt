// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.lavacrafter.plugin.api.PeerIdentity

/**
 * The plugin's only screen: what it is, a way to the host, and (P8-2) its license, the exact source it
 * was built from and the third-party notices it ships (assets/licenses, see tools/third_party_notices.py).
 */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showHome()
    }

    private fun showHome() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 48, 32, 24) }
        val title = TextView(this).apply { text = "Lava Math 计算插件\n界面与绘图由 lava_note 提供。"; textSize = 22f }
        root.addView(title)
        root.addView(Button(this).apply {
            text = "打开 lava_note"
            setOnClickListener {
                runCatching {
                    PeerIdentity.requireTrustedPackage(this@MainActivity, HostConfig.HOST_PACKAGE)
                    startActivity(requireNotNull(packageManager.getLaunchIntentForPackage(HostConfig.HOST_PACKAGE)))
                }.onFailure { title.text = "请先安装同签名的 lava_note" }
            }
        })
        root.addView(TextView(this).apply {
            setPadding(0, 32, 0, 8)
            text = "版本 ${packageManager.getPackageInfo(packageName, 0).versionName}\n" +
                "本程序是自由软件，按 GNU 通用公共许可证第3版（GPL-3.0-only）发布，不提供任何担保。" +
                "其中的 Symja 按 LGPL-3.0 发布，其他组件见“第三方声明”。\n" +
                "源代码：${BuildConfig.SOURCE_URL}（提交 ${BuildConfig.SOURCE_COMMIT}）\n" +
                "协议库：${BuildConfig.API_SOURCE_URL}（提交 ${BuildConfig.API_SOURCE_COMMIT}）"
        })
        listOf("源代码说明" to "SOURCE.txt", "第三方声明" to "THIRD_PARTY_NOTICES.txt", "GPL-3.0" to "GPL-3.0-only.txt",
            "LGPL-3.0" to "LGPL-3.0-only.txt", "LGPL-2.1" to "LGPL-2.1-only.txt", "Apache-2.0" to "Apache-2.0.txt").forEach { (label, file) ->
            root.addView(Button(this).apply { text = label; setOnClickListener { showText(file) } })
        }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(root) })
    }

    /** A license text as a list of paragraph chunks: the notices are 400 KB, too much for one TextView. */
    private fun showText(file: String) {
        val text = assets.open("licenses/$file").bufferedReader().use { it.readText() }
        val chunks = mutableListOf<String>()
        val chunk = StringBuilder()
        for (paragraph in text.split("\n\n")) {
            if (chunk.length + paragraph.length > 4000 && chunk.isNotEmpty()) { chunks += chunk.toString(); chunk.clear() }
            if (chunk.isNotEmpty()) chunk.append("\n\n")
            chunk.append(paragraph)
        }
        if (chunk.isNotEmpty()) chunks += chunk.toString()
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 16, 24, 0); fitsSystemWindows = true }
        page.addView(Button(this).apply { this.text = "返回"; setOnClickListener { showHome() } })
        page.addView(ListView(this).apply {
            divider = null
            adapter = object : ArrayAdapter<String>(this@MainActivity, 0, chunks) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                    ((convertView as? TextView) ?: TextView(context).apply { textSize = 12f; setTextIsSelectable(true) })
                        .apply { this.text = getItem(position) }
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(page)
    }
}
