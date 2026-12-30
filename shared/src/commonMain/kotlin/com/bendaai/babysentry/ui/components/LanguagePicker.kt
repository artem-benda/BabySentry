package com.bendaai.babysentry.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import com.bendaai.babysentry.AppLanguage
import com.bendaai.babysentry.Languages
import com.bendaai.babysentry.Strings
import com.bendaai.babysentry.navigation.Model

@Composable
internal fun LanguagePicker(model: Model) {
    var expanded by remember { mutableStateOf(false) }
    val choice = Languages.preference
    Box {
        TextButton({ expanded = true }) {
            Text("◎  ${Strings.language} · ${Languages.current.nativeName}  ▾")
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            (listOf(null) + AppLanguage.entries).forEach { language ->
                val active = choice == language
                DropdownMenuItem(
                    text = { Text(language?.nativeName ?: Strings.systemDefault) },
                    trailingIcon = { if (active) Text("✓") },
                    modifier = Modifier.semantics { selected = active },
                    onClick = {
                        expanded = false
                        if (!active) model.selectLanguage(language)
                    }
                )
            }
        }
    }
}
