package app.postbuddy.ai

import android.content.Context
import java.io.File

/** Android: Modell im App-Speicher (files/models), wie bisher. */
fun ModelStore(context: Context): ModelStore = ModelStore(File(context.filesDir, "models"))
