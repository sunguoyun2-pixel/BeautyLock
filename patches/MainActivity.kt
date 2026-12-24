package com.beautylock.app

import android.app.WallpaperManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    private val photos = mutableListOf<CommonsPhoto>()
    private lateinit var status: TextView
    private lateinit var grid: GridView
    private lateinit var adapter: PhotoAdapter
    private var query = "adult woman portrait photography"
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 20, 16, 12)
            setBackgroundColor(Color.rgb(24, 20, 27))
        }
        root.addView(TextView(this).apply {
            text = "BeautyLock ✨"
            textSize = 28f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(255, 214, 235))
        })
        root.addView(TextView(this).apply {
            text = "免费开放图片 · 查看作者与授权信息"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.LTGRAY)
            setPadding(0, 5, 0, 12)
        })
        val tabs = LinearLayout(this)
        tabs.addView(button("性感写真") { load("adult woman fashion portrait photography") }, weight())
        tabs.addView(button("阳光活力") { load("adult woman smiling outdoor portrait photography") }, weight())
        root.addView(tabs)
        val actions = LinearLayout(this)
        actions.addView(button("换一批") { load(query) }, weight())
        actions.addView(button("随机设锁屏") {
            photos.randomOrNull()?.let { setWallpaper(it) } ?: toast("先加载图片哦")
        }, weight())
        root.addView(actions)
        val auto = Button(this).apply {
            isAllCaps = false
            textSize = 12f
            text = if (getSharedPreferences("beautylock", MODE_PRIVATE).getBoolean("auto", false)) "关闭亮屏自动换壁纸" else "开启亮屏自动换壁纸"
            setOnClickListener {
                val prefs = getSharedPreferences("beautylock", MODE_PRIVATE)
                val enabled = !prefs.getBoolean("auto", false)
                prefs.edit().putBoolean("auto", enabled).apply()
                if (enabled) androidx.core.content.ContextCompat.startForegroundService(this@MainActivity, android.content.Intent(this@MainActivity, ScreenChangeService::class.java))
                else stopService(android.content.Intent(this@MainActivity, ScreenChangeService::class.java))
                text = if (enabled) "关闭亮屏自动换壁纸" else "开启亮屏自动换壁纸"
                toast(if (enabled) "自动更换已开启" else "自动更换已关闭")
            }
        }
        root.addView(auto)
        status = TextView(this).apply {
            text = "正在连接免费图片库…"
            textSize = 12f
            setTextColor(Color.rgb(238, 218, 230))
            setPadding(4, 12, 4, 10)
        }
        root.addView(status)
        grid = GridView(this).apply {
            numColumns = 2
            horizontalSpacing = 8
            verticalSpacing = 8
        }
        adapter = PhotoAdapter()
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, position, _ -> showPhoto(photos[position]) }
        root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        load(query)
    }

    private fun weight() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 12f
        setOnClickListener { action() }
    }

    private fun load(search: String) {
        if (loading) return
        loading = true
        query = search
        status.text = "正在从 Wikimedia Commons 搜索开放授权图片…"
        thread {
            try {
                val found = CommonsImages.search(search)
                runOnUiThread {
                    photos.clear()
                    photos.addAll(found)
                    adapter.notifyDataSetChanged()
                    status.text = if (found.isEmpty()) "没有找到符合筛选条件的图片，试试换一批。" else "找到 ${found.size} 张图片。点图片查看授权或设置壁纸。"
                    loading = false
                }
            } catch (_: Exception) {
                runOnUiThread {
                    status.text = "加载失败，请检查网络后重试。"
                    loading = false
                }
            }
        }
    }

    private fun showPhoto(photo: CommonsPhoto) {
        android.app.AlertDialog.Builder(this)
            .setTitle(photo.title.substringAfter("File:"))
            .setMessage("作者：${photo.author}\n许可：${photo.license}\n\n原始来源：\n${photo.page}")
            .setPositiveButton("设为锁屏") { _, _ -> setWallpaper(photo) }
            .setNeutralButton("查看原图页面") { _, _ ->
                startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(photo.page)))
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun setWallpaper(photo: CommonsPhoto) {
        status.text = "正在下载并设置锁屏壁纸…"
        Glide.with(this).asBitmap().load(photo.original).override(1440, 2560).into(object : CustomTarget<Bitmap>() {
            override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                try {
                    WallpaperManager.getInstance(this@MainActivity).setBitmap(resource, null, true, WallpaperManager.FLAG_LOCK)
                    status.text = "锁屏壁纸设置成功啦！💗"
                } catch (_: Exception) { status.text = "设置失败，请检查系统壁纸权限。" }
            }
            override fun onLoadCleared(placeholder: Drawable?) {}
        })
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private inner class PhotoAdapter : BaseAdapter() {
        override fun getCount() = photos.size
        override fun getItem(position: Int) = photos[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val image = (convertView as? ImageView) ?: ImageView(this@MainActivity).apply {
                layoutParams = AbsListView.LayoutParams(-1, 260)
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(Color.DKGRAY)
            }
            Glide.with(this@MainActivity).load(getItem(position).thumbnail).centerCrop().into(image)
            return image
        }
    }
}