package com.cocoashield.app.ui.components

import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.cocoashield.app.ui.theme.DeepNavy
import com.cocoashield.app.ui.theme.EmeraldPrimary
import java.io.File

@Composable
fun DiagnosisPhoto(
    photoPath: String,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val model: Any? = remember(photoPath) {
        when {
            photoPath.startsWith("/") -> {
                val file = File(photoPath)
                if (file.exists()) file else null
            }
            photoPath.startsWith("http://") || photoPath.startsWith("https://") -> photoPath
            photoPath.startsWith("data:image/") -> {
                val commaIdx = photoPath.indexOf(',')
                if (commaIdx != -1 && commaIdx + 1 < photoPath.length) {
                    runCatching {
                        Base64.decode(photoPath.substring(commaIdx + 1), Base64.DEFAULT)
                    }.getOrNull()
                } else null
            }
            else -> null
        }
    }

    Box(
        modifier = modifier.background(DeepNavy),
        contentAlignment = Alignment.Center
    ) {
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Eco,
                contentDescription = contentDescription,
                tint = EmeraldPrimary.copy(alpha = 0.4f),
                modifier = Modifier.size(30.dp)
            )
        }
    }
}
