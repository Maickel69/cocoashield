package com.cocoashield.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Eco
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
                imageVector = Icons.Default.Eco,
                contentDescription = contentDescription,
                tint = EmeraldPrimary.copy(alpha = 0.45f),
                modifier = Modifier.size(32.dp)
            )
        }
    }
}
