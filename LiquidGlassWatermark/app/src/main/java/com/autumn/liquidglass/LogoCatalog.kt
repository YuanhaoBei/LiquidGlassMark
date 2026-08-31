package com.autumn.liquidglass

import android.content.Context
import android.graphics.drawable.Drawable
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat

enum class AppLogo(
    val id: String,
    val label: String,
    @DrawableRes val resId: Int
) {
    Apple("apple", "Apple", R.drawable.lg_logo_apple),
    Huawei("huawei", "华为", R.drawable.lg_logo_huawei),
    Xiaomi("xiaomi", "小米", R.drawable.lg_logo_xiaomi),
    Oppo("oppo", "OPPO", R.drawable.lg_logo_oppo),
    Vivo("vivo", "vivo", R.drawable.lg_logo_vivo),
    Honor("honor", "荣耀", R.drawable.lg_logo_honor),
    Samsung("samsung", "三星", R.drawable.lg_logo_samsung),
    OnePlus("oneplus", "一加", R.drawable.lg_logo_oneplus),
    Nikon("nikon", "尼康", R.drawable.lg_logo_nikon),
    Sony("sony", "索尼", R.drawable.lg_logo_sony),
    Fujifilm("fujifilm", "富士", R.drawable.lg_logo_fujifilm),
    Leica("leica", "徕卡", R.drawable.lg_logo_leica),
    Dji("dji", "大疆", R.drawable.lg_logo_dji)
}

object LogoCatalog {
    val defaultId = AppLogo.Apple.id

    fun byId(id: String): AppLogo = AppLogo.entries.firstOrNull { it.id == id } ?: AppLogo.Apple

    fun drawable(context: Context, id: String): Drawable? {
        val logo = byId(id)
        return ContextCompat.getDrawable(context, logo.resId)?.mutate()
    }
}
