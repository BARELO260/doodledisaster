package com.doodledisaster.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.viewModels
import com.doodledisaster.app.monetization.MonetizationViewModel
import com.doodledisaster.app.ui.theme.DoodleTheme

// AppCompatActivity (no ComponentActivity a secas): necesario para el selector de idioma por app en Android < 13.
class MainActivity : AppCompatActivity() {
    private val monetization: MonetizationViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { DoodleTheme { AppNav() } }
        monetization.start(this) // consentimiento + anuncios + facturación (solo se inicializa una vez)
    }
}
