package com.doodledisaster.app.data

import android.content.Context
import android.content.res.Configuration
import com.doodledisaster.app.R
import com.doodledisaster.core.Category
import com.doodledisaster.core.Difficulty
import com.doodledisaster.core.DifficultySetting
import com.doodledisaster.core.Phrase
import com.doodledisaster.core.PhraseProvider
import java.util.Locale

/**
 * Lee las frases de res/values[-xx]/phrases.xml (generado desde el servidor, mismos ids en todos los
 * idiomas). [langTag] es el idioma de las FRASES de la partida; si no existe, Android cae a inglés.
 */
class AndroidPhraseProvider(context: Context, langTag: String) : PhraseProvider {
    private val res = context.createConfigurationContext(
        Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(langTag)) }
    ).resources

    private val arrays = mapOf(
        Category.ANIMALS to R.array.phrases_animals, Category.ABSURD to R.array.phrases_absurd,
        Category.MOVIES to R.array.phrases_movies, Category.FOOD to R.array.phrases_food,
        Category.OBJECTS to R.array.phrases_objects, Category.CHARACTERS to R.array.phrases_characters,
        Category.EVERYDAY to R.array.phrases_everyday,
    )

    override fun pool(categories: Set<Category>, difficulty: DifficultySetting): List<Phrase> =
        Category.values().filter { it in categories }.flatMap { cat ->
            val items = res.getStringArray(arrays.getValue(cat))
            Difficulty.values().filter { difficulty == null || it == difficulty }.flatMap { d ->
                (0..1).map { k -> Phrase("${cat.key}.${d.key}.$k", items[d.ordinal * 2 + k], cat, d) }
            }
        }
}
