package com.smartbattery.alert.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * "কীভাবে ব্যবহার করবে" — Bengali step-by-step guide for every feature.
 * Reached from the dashboard; each section is one feature, in the order
 * a new user needs it.
 */
@Composable
fun GuideScreen(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("কীভাবে ব্যবহার করবে", style = MaterialTheme.typography.titleLarge)
        guideSections.forEach { (title, body) ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(body, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onBack) { Text("ড্যাশবোর্ডে ফিরো") }
    }
}

private val guideSections = listOf(
    "১. শুরু করা" to
        "অ্যাপ খুলে নোটিফিকেশন অনুমতি দাও। Settings-এ গিয়ে Smart Event Mode চালু আছে দেখো — এই মোডেই অ্যালার্ম নিজে থেকে বাজে। Background OFF থাকলে শুধু Check Now কাজ করে, বন্ধ থাকলে কিছু হয় না।",
    "২. কত %-এ অ্যালার্ম বাজবে" to
        "Settings → Alert thresholds। ১০০%-এর Enabled চালু রাখো। ১০০% না চাইলে ১০০% বন্ধ করে ৯০% বা ৮০% চালু করো। নিজের সংখ্যা চাইলে Custom %-এ লিখে Save চাপো — যেমন ৮৫। প্রতিটা থ্রেশহোল্ডে আলাদা করে নোটিফিকেশন, অ্যালার্ম সাউন্ড আর ভাইব্রেশন চালু/বন্ধ করা যায়।",
    "৩. চার্জ হতে কতক্ষণ" to
        "চার্জার লাগালে ড্যাশবোর্ডে Charging estimate কার্ড আসে — কত %/মিনিটে চার্জ হচ্ছে, ১০০% হতে আর কত মিনিট, কয়টায় পূর্ণ হবে, আর ৮৫%-এর মতো চালু থ্রেশহোল্ড হতে কতক্ষণ। সবে লাগালে প্রথমে Calculating… দেখায় — লেভেল ১% বাড়লেই হিসাব আসে।",
    "৪. লক স্ক্রিনে বড় অ্যালার্ম" to
        "থ্রেশহোল্ডে পৌঁছালে স্ক্রিন লক থাকলেও বড় করে লেখা আসে — \"চার্জ থেকে খুলো\" + %। নিচের বড় \"বন্ধ করো\" বাটন চাপলেই অ্যালার্ম থামে। Back চাপলেও থামে।",
    "৫. চার্জার আর WiFi অ্যালার্ট" to
        "Settings → Connection alerts। চার্জার খুলে গেলে \"চার্জ বন্ধ হয়ে গেছে\" জানাবে। WiFi বন্ধ হলে জানাবে, আর WiFi-তে আসল ইন্টারনেট পেলে জানাবে — শুধু রাউটারে কানেক্ট হলেই না।",
    "৬. গরম হলে সতর্কতা" to
        "ব্যাটারি ৪০°C-এর বেশি গরম হলে অ্যালার্ম বাজবে — \"ব্যাটারি গরম হয়ে গেছে\"। চার্জার খুলে ঠান্ডা হতে দাও। ৩৮°C-এর নিচে নামলে আবার চালু হবে। Settings → Overheat alert থেকে চালু/বন্ধ করা যায়।",
    "৭. বাংলায় ভয়েসে বলা" to
        "Settings → Alarm → \"বাংলায় ভয়েসে বলো\" চালু করলে থ্রেশহোল্ডে পৌঁছালে ফোন মুখে বলে দেবে — যেমন \"ব্যাটারি ৮৫ শতাংশ হয়েছে\"। \"ভয়েস পরীক্ষা করো\" চাপলে এখনই শুনতে পারবে। ফোনে বাংলা ভয়েস না থাকলে সিস্টেমের সাধারণ ভয়েসে বলবে।",
    "৮. চার্জিং ইতিহাস আর উইজেট" to
        "ড্যাশবোর্ডের \"চার্জিং ইতিহাস\" চাপলে শেষ ৩০টা সেশন দেখাবে — কখন চার্জ দিলে, কতক্ষণে কত % হইলো। হোম স্ক্রিনে উইজেট বসাতে হোম স্ক্রিনে চেপে ধরে Widgets → Smart Battery Alert Pro বেছে নাও।",
    "৯. ১০০% রিমাইন্ডার" to
        "১০০% হয়ে চার্জার না খুললে ৫ মিনিট পর পর আবার মনে করিয়ে দেবে। Settings → ১০০% রিমাইন্ডার থেকে বন্ধ করা যায়।",
    "১০. অ্যাপ আপডেট করা" to
        "Settings → অ্যাপ আপডেট → \"আপডেট চেক করো\" চাপো। নতুন ভার্সন থাকলে \"নতুন আপডেট এসেছে\" আসবে — \"ডাউনলোড ও ইনস্টল করো\" চাপলেই নতুন APK নামবে আর ইনস্টল প্রম্পট আসবে। প্রথমবার \"অজানা অ্যাপ ইনস্টল\" অনুমতি চাইতে পারে — সিস্টেমের স্ক্রিনেই দিতে হবে। অ্যাপ খুললেও নিজে থেকে একবার চেক করে।",
    "১১. অ্যালার্ম না বাজলে" to
        "প্রথমবার অ্যাপ খুললে অনুমতি চেকলিস্ট আসে — প্রতিটার পাশে ✓ থাকলে ঠিক আছে। Advanced Setup খুলে যেকোনো সময় আবার দেখতে পারবে — বাটন চাপলেই ঠিক ওই সেটিংস পেজে যাবে। তারপর Test Alarm চাপো।"
)
