package com.playmusic.app.ui.theme

import com.playmusic.app.R
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Một dải ở Trang chủ: nền, tên, dòng phụ, viền */
class StripLook(val bg: Color, val ink: Color, val sub: Color, val line: Color? = null)

/** Chỗ đặt ảnh bìa trên vật ở giữa Trang chủ (đĩa, khoanh gỗ...), tính theo khung 246 */
class ArtSpot(val size: Float, val x: Float = 0f, val y: Float = 0f, val round: Boolean = true)

/**
 * Phần hình của một phong cách có hình nền (10 mẫu người dùng đã xem). Nền tối hay sáng là cố định theo hình.
 * Hình vẽ bằng giao-dien/tao-anh.js, font lấy bằng giao-dien/tao-font.py.
 */
class Scene(
    val key: String,
    val light: Boolean,
    @DrawableRes val bg: Int,
    @DrawableRes val hero: Int,
    val art: ArtSpot?,
    val ink: Color,
    /** nút phát ở Trang chủ và trang đọc */
    val accent: Color, val onAccent: Color,
    /** miếng lót dưới chữ và nút nằm trên hình nền; null là chữ đọc rõ sẵn */
    val pill: Color?,
    val strips: List<StripLook>,
    val stripShape: Shape,
    val stripLine: Int = 0,
    /** bóng cứng kiểu truyện tranh */
    val hardShadow: Boolean = false,
    /** chữ karaoke đã hát tới */
    val sung: Color,
    /** trang đọc: màu câu đang đọc, thanh nghe, chữ trên thanh nghe */
    val mark: Color, val bar: Color, val onBar: Color,
    val headFile: String, val bodyFile: String,
) {
    val square get() = hardShadow || key == "neon"
}

private fun c(v: Long) = Color(v)
private fun four(bg: Long, ink: Long, sub: Long, line: Long? = null) = List(4) { StripLook(c(bg), c(ink), c(sub), line?.let { c(it) }) }
private fun head(id: Int) = FontFamily(Font(id, FontWeight.Bold))
private fun body(a: Int, b: Int) = FontFamily(Font(a, FontWeight.Normal), Font(b, FontWeight.Bold))

/** Các file font trang đọc truyện được phép xin: tên trong địa chỉ /phong/... */
val SceneFonts = mapOf(
    "quicksand" to R.font.f_quicksand_dam, "charm" to R.font.f_charm_dam, "paytone" to R.font.f_paytone_one_dam,
    "chakra" to R.font.f_chakra_petch_thuong, "chakra-dam" to R.font.f_chakra_petch_dam,
    "lexend" to R.font.f_lexend_thuong, "lexend-dam" to R.font.f_lexend_dam, "baloo" to R.font.f_baloo_2_dam,
    "mali" to R.font.f_mali_dam, "philosopher" to R.font.f_philosopher_dam, "bangers" to R.font.f_bangers_dam,
    "playfair" to R.font.f_playfair_display_dam, "nunito" to R.font.f_nunito_thuong, "noto" to R.font.f_noto_serif_thuong,
    "bevietnam" to R.font.f_be_vietnam_pro_thuong, "literata" to R.font.f_literata_thuong, "bitter" to R.font.f_bitter_thuong, "lora" to R.font.f_lora_thuong,
)

val SceneStyles: List<AppStyle> = listOf(
    AppStyle("dem", "Đêm sao", "Trời đêm, trăng và nốt nhạc",
        c(0xFFFFD772), c(0xFFFFB86B), c(0xFFFF8FB1), c(0xFF111A4A), c(0xFF1A2466), c(0xFF243080), c(0xFFCCD5FF), corner = 20,
        font = body(R.font.f_nunito_thuong, R.font.f_nunito_dam), onPrimary = c(0xFF1A2258), head = head(R.font.f_quicksand_dam),
        scene = Scene("dem", false, R.drawable.nen_dem, R.drawable.vat_dem, ArtSpot(108f), Color.White, c(0xFFFFD772), c(0xFF1A2258), null,
            four(0xD91A2466, 0xFFFFFFFF, 0xFFCCD5FF, 0x558F9DF0), RoundedCornerShape(26.dp), 1, sung = c(0xFFFFD772),
            mark = c(0xFF443F52), bar = c(0xFF1A2466), onBar = Color.White, headFile = "quicksand", bodyFile = "nunito")),
    AppStyle("muc", "Thủy mặc kiếm hiệp", "Núi mực tàu, mặt trời đỏ",
        c(0xFFB53324), c(0xFF8C2A1E), c(0xFFB53324), c(0xFFEBEEE8), c(0xFFF8F9F5), c(0xFFDDE3DC), c(0xFF46534F), corner = 6,
        font = body(R.font.f_noto_serif_thuong, R.font.f_noto_serif_dam), head = head(R.font.f_charm_dam),
        scene = Scene("muc", true, R.drawable.nen_muc, R.drawable.vat_muc, ArtSpot(100f), c(0xFF1D2827), c(0xFFB53324), Color.White, c(0xC8EEF0EA),
            four(0xE6F6F7F2, 0xFF1D2827, 0xFF46534F, 0xFF26302F), RoundedCornerShape(4.dp), 1, sung = c(0xFFB53324),
            mark = c(0xFFE0CCC5), bar = c(0xFFDFE5DF), onBar = c(0xFF1D2827), headFile = "charm", bodyFile = "noto")),
    AppStyle("cassette", "Băng cassette", "Vàng cam hoài cổ, chữ đậm",
        c(0xFF1F5C63), c(0xFF2F7A80), c(0xFFC6402B), c(0xFFFDF0D2), c(0xFFFFF8E6), c(0xFFF8DF9F), c(0xFF6A3A40), corner = 14,
        font = body(R.font.f_be_vietnam_pro_thuong, R.font.f_be_vietnam_pro_dam), head = head(R.font.f_paytone_one_dam),
        scene = Scene("cassette", true, R.drawable.nen_cassette, R.drawable.vat_cassette, null, c(0xFF3A1420), c(0xFF1F5C63), Color.White, c(0xFFF2B632),
            listOf(StripLook(c(0xFF1F5C63), Color.White, c(0xFFD5ECEC)), StripLook(c(0xFFFBE9C0), c(0xFF3A1420), c(0xFF6A3A40)),
                StripLook(c(0xFF7C2438), Color.White, c(0xFFF7D4D4)), StripLook(c(0xFFF2B632), c(0xFF3A1420), c(0xFF54252E))),
            RoundedCornerShape(14.dp), sung = c(0xFFFFCF4A),
            mark = c(0xFFF7D283), bar = c(0xFFF2B632), onBar = c(0xFF3A1420), headFile = "paytone", bodyFile = "bevietnam")),
    AppStyle("pho", "Thành phố neon", "Tím đậm, viền sáng xanh hồng",
        c(0xFF35F2FF), c(0xFF8FD8FF), c(0xFFFF7AB8), c(0xFF12022F), c(0xFF200745), c(0xFF2D0D5E), c(0xFFEBDCFF), corner = 4,
        font = body(R.font.f_chakra_petch_thuong, R.font.f_chakra_petch_dam), onPrimary = c(0xFF14022F), head = head(R.font.f_chakra_petch_dam),
        scene = Scene("neon", false, R.drawable.nen_neon, R.drawable.vat_neon, ArtSpot(71f), Color.White, c(0xFF35F2FF), c(0xFF14022F), c(0xB812022F),
            listOf(StripLook(c(0xF014032F), c(0xFF35F2FF), c(0xFFD9F9FF), c(0xFF35F2FF)), StripLook(c(0xF014032F), c(0xFFFF7AB8), c(0xFFFFDCEC), c(0xFFFF7AB8)),
                StripLook(c(0xF014032F), c(0xFFFFE14D), c(0xFFFFF6C9), c(0xFFFFE14D)), StripLook(c(0xF014032F), c(0xFFC79BFF), c(0xFFEBDCFF), c(0xFFC79BFF))),
            RoundedCornerShape(2.dp), 2, sung = c(0xFF35F2FF),
            mark = c(0xFF590F4D), bar = c(0xFF250750), onBar = Color.White, headFile = "chakra-dam", bodyFile = "chakra")),
    AppStyle("song", "Sóng nhạc sáng", "Trắng xanh, gọn và dễ đọc",
        c(0xFF1465E0), c(0xFF2F7BEA), c(0xFFD6336C), c(0xFFF6FAFF), Color.White, c(0xFFE3EFFF), c(0xFF4A6084), corner = 18,
        font = body(R.font.f_lexend_thuong, R.font.f_lexend_dam), head = head(R.font.f_lexend_dam),
        scene = Scene("song", true, R.drawable.nen_song, R.drawable.vat_song, ArtSpot(200f, round = false), c(0xFF0C2347), c(0xFF1465E0), Color.White, null,
            four(0xFFFFFFFF, 0xFF0C2347, 0xFF4A6084), RoundedCornerShape(20.dp), sung = c(0xFF1465E0),
            mark = c(0xFFD6E5FB), bar = c(0xFFE3EFFF), onBar = c(0xFF0C2347), headFile = "lexend-dam", bodyFile = "lexend")),
    AppStyle("may", "Mây hồng dễ thương", "Mèo đeo tai nghe, cầu vồng",
        c(0xFFD83A73), c(0xFFC2407F), c(0xFFD83A73), c(0xFFFFF3F8), Color.White, c(0xFFFFDFEA), c(0xFF7D3B5C), corner = 26,
        font = body(R.font.f_nunito_thuong, R.font.f_nunito_dam), head = head(R.font.f_baloo_2_dam),
        scene = Scene("may", true, R.drawable.nen_may, R.drawable.vat_may, null, c(0xFF6B1F45), c(0xFFD83A73), Color.White, c(0xD0FFFFFF),
            listOf(StripLook(c(0xFFFFB8D0), c(0xFF5F1739), c(0xFF6B2346), Color.White), StripLook(c(0xFFFFD9A8), c(0xFF5C3206), c(0xFF6B4010), Color.White),
                StripLook(c(0xFFC5B8FF), c(0xFF33207A), c(0xFF402C86), Color.White), StripLook(c(0xFFA9E5C9), c(0xFF0D4A33), c(0xFF17563D), Color.White)),
            RoundedCornerShape(34.dp), 3, sung = c(0xFFB01657),
            mark = c(0xFFFFCFE0), bar = c(0xFFFFD6E4), onBar = c(0xFF6B1F45), headFile = "baloo", bodyFile = "nunito")),
    AppStyle("mua", "Đêm mưa bên cửa sổ", "Mưa phố, đèn vàng, mèo và sách",
        c(0xFFFFC46B), c(0xFFF0A65A), c(0xFFFF9C8A), c(0xFF2B1F26), c(0xFF3A2A33), c(0xFF4B3742), c(0xFFF0D5CB), corner = 16,
        font = body(R.font.f_literata_thuong, R.font.f_literata_dam), onPrimary = c(0xFF33201F), head = head(R.font.f_mali_dam),
        scene = Scene("mua", false, R.drawable.nen_mua, R.drawable.vat_mua, ArtSpot(66f, -18f, -2f), c(0xFFFFF3DF), c(0xFFFFC46B), c(0xFF33201F), c(0xB02A1D28),
            listOf(StripLook(c(0xFF5A3B45), c(0xFFFFF3DF), c(0xFFF0D5CB)), StripLook(c(0xFF70403A), c(0xFFFFF3DF), c(0xFFF6D6C8)),
                StripLook(c(0xFF3D4769), c(0xFFFFF3DF), c(0xFFD6DEF7)), StripLook(c(0xFF37584F), c(0xFFFFF3DF), c(0xFFD2E8DC))),
            RoundedCornerShape(16.dp), sung = c(0xFFFFC46B),
            mark = c(0xFF533E33), bar = c(0xFF44303A), onBar = c(0xFFFFF3DF), headFile = "mali", bodyFile = "literata")),
    AppStyle("rung", "Rừng sớm mai", "Rừng thông, đĩa nhạc bằng gỗ",
        c(0xFF2B6A48), c(0xFF3F7F55), c(0xFFB4532A), c(0xFFF1F1DB), c(0xFFFBFAEC), c(0xFFDFE6C4), c(0xFF3D5A48), corner = 16,
        font = body(R.font.f_bitter_thuong, R.font.f_bitter_dam), head = head(R.font.f_philosopher_dam),
        scene = Scene("rung", true, R.drawable.nen_rung, R.drawable.vat_rung, ArtSpot(96f), c(0xFF123524), c(0xFFF3D77A), c(0xFF1A3D2B), c(0xF0F4F3DC),
            four(0xF2F4F3DC, 0xFF173F2B, 0xFF3D5A48), RoundedCornerShape(40.dp, 12.dp, 40.dp, 12.dp), sung = c(0xFFA14A12),
            mark = c(0xFFCFE2AE), bar = c(0xFF1D5139), onBar = Color.White, headFile = "philosopher", bodyFile = "bitter")),
    AppStyle("comic", "Truyện tranh", "Vàng đỏ xanh rực, viền đen đậm",
        c(0xFFD3141F), c(0xFFB80F3A), c(0xFFD3141F), Color.White, c(0xFFFFF8D6), c(0xFFFFEC8A), c(0xFF333333), corner = 2,
        font = body(R.font.f_be_vietnam_pro_thuong, R.font.f_be_vietnam_pro_dam), head = head(R.font.f_bangers_dam),
        scene = Scene("comic", true, R.drawable.nen_comic, R.drawable.vat_comic, ArtSpot(64f), c(0xFF111111), c(0xFFE8202C), Color.White, Color.White,
            listOf(StripLook(Color.White, c(0xFF111111), c(0xFF333333), c(0xFF111111)), StripLook(c(0xFFE8202C), Color.White, Color.White, c(0xFF111111)),
                StripLook(c(0xFFFFD91A), c(0xFF111111), c(0xFF333333), c(0xFF111111)), StripLook(c(0xFF7A2FD0), Color.White, c(0xFFF0E3FF), c(0xFF111111))),
            RoundedCornerShape(0.dp), 3, hardShadow = true, sung = c(0xFFD3141F),
            mark = c(0xFFFFE65C), bar = c(0xFF29A3FF), onBar = c(0xFF111111), headFile = "bangers", bodyFile = "bevietnam")),
    AppStyle("phongtra", "Phòng trà đêm nhạc", "Màn nhung đỏ, chữ vàng, phím đàn",
        c(0xFFE3B65B), c(0xFFC9943A), c(0xFFFF8A7A), c(0xFF1D0508), c(0xFF2E0A11), c(0xFF45121D), c(0xFFE8C9A0), corner = 10,
        font = body(R.font.f_lora_thuong, R.font.f_lora_dam), onPrimary = c(0xFF2A050C), head = head(R.font.f_playfair_display_dam),
        scene = Scene("phongtra", false, R.drawable.nen_phongtra, R.drawable.vat_phongtra, ArtSpot(85f), c(0xFFFFECCB), c(0xFFE3B65B), c(0xFF2A050C), c(0xB02A050C),
            four(0xFF3A0A13, 0xFFFFE6B8, 0xFFE8C9A0, 0xFFE3B65B), RoundedCornerShape(8.dp), 1, sung = c(0xFFFFCF63),
            mark = c(0xFF4A2A1C), bar = c(0xFF3A0A13), onBar = c(0xFFFFECCB), headFile = "playfair", bodyFile = "lora")),
)

/** Hình nền của phong cách đang chọn. Trang chủ hiện rõ; màn hình khác phủ màu nền lên (veil) để chữ dễ đọc. */
@Composable
fun SceneBackdrop(scene: Scene, veil: Color = Color.Transparent) {
    Box(Modifier.fillMaxSize()) {
        Image(painterResource(scene.bg), null, Modifier.fillMaxSize(), alignment = Alignment.BottomCenter, contentScale = ContentScale.Crop)
        Spacer(Modifier.fillMaxSize().background(veil))
    }
}

/** Miếng lót dưới chữ và nút nằm trên hình nền */
fun Modifier.scenePill(scene: Scene?, round: Int = 16): Modifier {
    val p = scene?.pill ?: return this
    val shape = RoundedCornerShape(if (scene.square) 2.dp else round.dp)
    return clip(shape).background(p).then(if (scene.hardShadow) Modifier.border(3.dp, scene.ink, shape) else Modifier)
}
