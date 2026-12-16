package com.rrajath.expander

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import com.rrajath.expander.data.Snippet
import com.rrajath.expander.ui.SnippetSortMode
import com.rrajath.expander.ui.screens.*
import com.rrajath.expander.ui.theme.ExpanderTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ko-rKR-w412dp-h890dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenRenderTest {
    @Test fun screens() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val screen = mutableStateOf("home")
        val items = listOf(
            Snippet(1,"계좌1","123456-00-0001",alias = "국민은행"),
            Snippet(2,"계좌2","1000-0000-0002",alias = "토스뱅크"),
            Snippet(3,"이메일1","hello@example.com",alias = "개인"),
            Snippet(4,"주소1","서울시 마포구 예시로 12, 101동 502호",alias = "집"),
            Snippet(5,"이메일2","studio@example.org",alias = "회사"),
            Snippet(6,"인사","안녕하세요. 연락 주셔서 감사합니다!",false)
        )
        activity.setContent {
            ExpanderTheme(darkTheme = screen.value.endsWith("dark")) {
                when(screen.value.removeSuffix("-dark")) {
                    "home" -> SnippetListScreen(items, "", SnippetSortMode.RECENTLY_ADDED,
                        {}, {}, {}, {}, {}, {}, {})
                    "settings" -> SettingsScreen({}, {}, {})
                    else -> AddEditSnippetScreen(items[1], { _,_,_ -> }, {})
                }
            }
        }
        for (key in listOf("home","edit","settings","home-dark","settings-dark")) {
            screen.value = key
            shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS)
            val view = activity.window.decorView
            val image = Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            java.io.File("build/picker").apply { mkdirs() }.resolve("$key.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            image.recycle()
        }
        controller.pause().stop().destroy()
    }
}
