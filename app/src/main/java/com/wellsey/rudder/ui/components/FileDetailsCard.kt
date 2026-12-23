package com.wellsey.rudder.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.FileDetails

/** A tidy list of a file's details: label on the left, value on the right, yes/no answers coloured. */
@Composable
fun FileDetailsList(rows: List<FileDetails.Row>, modifier: Modifier = Modifier) {
    Column(modifier) {
        for (r in rows) {
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Text(r.label, color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.width(110.dp))
                Text(
                    r.value, fontSize = 13.sp, fontWeight = if (r.good != null) FontWeight.SemiBold else FontWeight.Normal,
                    color = when (r.good) { true -> Palette.Green; false -> Palette.Text; null -> Palette.Text },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
