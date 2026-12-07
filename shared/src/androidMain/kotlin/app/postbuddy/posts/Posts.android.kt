package app.postbuddy.posts

import android.content.Context

/** Android: post_rules.json im App-Speicher, wie bisher. */
fun PostRulesStore(context: Context): PostRulesStore = PostRulesStore(context.filesDir)
