package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ChangeHistory
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ForkRight
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Verified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.ui.theme.MapBlue
import com.example.ui.theme.MapBlueBorder
import com.example.ui.theme.MapBlueSoftBg
import com.example.ui.theme.MapGreen
import com.example.ui.theme.MapGreenBorder
import com.example.ui.theme.MapGreenSoftBg
import com.example.ui.theme.MapOrange
import com.example.ui.theme.MapOrangeBorder
import com.example.ui.theme.MapOrangeSoftBg
import com.example.ui.theme.MapPurple
import com.example.ui.theme.MapPurpleBorder
import com.example.ui.theme.MapPurpleSoftBg
import com.example.ui.theme.MapRed
import com.example.ui.theme.MapRedBorder
import com.example.ui.theme.MapRedSoftBg
import com.example.ui.theme.SurveyNavy

enum class GuideTool(
    val labelBn: String,
    val subtitleBn: String,
    val accentColor: Color,
    val icon: ImageVector,
) {
    PANTOGRAPH(
        labelBn = "প্যান্টাগ্রাফ",
        subtitleBn = "দুটি মৌজা নকশা (যেমন CS/RS ও BS) নিখুঁতভাবে একসাথে মেলানোর প্রতিটি কাজ আলাদা করে।",
        accentColor = SurveyNavy,
        icon = Icons.Filled.Architecture,
    ),
    MAP_NOKSHA(
        labelBn = "ম্যাপে নকশা",
        subtitleBn = "স্যাটেলাইট ম্যাপের ওপর মৌজা নকশা বসিয়ে দাগ শনাক্ত, পরিমাপ ও KMZ এক্সপোর্টের প্রতিটি কাজ।",
        accentColor = MapGreen,
        icon = Icons.Filled.Map,
    ),
    PLOT_PLANNING(
        labelBn = "প্লট প্ল্যানিং",
        subtitleBn = "জমি ভাগবণ্টন, রাস্তা তৈরি, বাহু দিয়ে ডিজাইন ও প্রিন্ট PDF রিপোর্ট তৈরির সম্পূর্ণ নিয়ম।",
        accentColor = MapOrange,
        icon = Icons.Filled.GridView,
    ),
    AUTO_DAG(
        labelBn = "অটো দাগ",
        subtitleBn = "PDF, ছবি বা TIFF মৌজা নকশায় এক ট্যাপে দাগ শনাক্ত, স্কেল ক্যালিব্রেশন ও PDF/CSV রিপোর্ট তৈরির নিয়ম।",
        accentColor = MapPurple,
        icon = Icons.Filled.AutoFixHigh,
    ),
    MAP_DIGITIZE(
        labelBn = "নকশা ডিজিটালাইজড",
        subtitleBn = "হাতে আঁকা ছাড়াই পুরো মৌজা নকশাকে CAD ভেক্টর, দাগ নম্বর, PDF সারণি ও DXF ফাইলে রূপান্তরের নিয়ম।",
        accentColor = SurveyNavy,
        icon = Icons.Filled.Layers,
    ),
}

data class GuideTaskTopic(
    val id: String,
    val title: String,
    val whenToUse: String,
    val icon: ImageVector,
    val accentColor: Color,
    val softBg: Color,
    val borderColor: Color,
    val steps: List<String>,
    val tip: String? = null,
)

fun guideTopicsFor(tool: GuideTool): List<GuideTaskTopic> = when (tool) {
    GuideTool.PANTOGRAPH -> pantographGuideTopics
    GuideTool.MAP_NOKSHA -> mapNokshaGuideTopics
    GuideTool.PLOT_PLANNING -> plotPlanningGuideTopics
    GuideTool.AUTO_DAG -> autoDagGuideTopics
    GuideTool.MAP_DIGITIZE -> mapDigitizeGuideTopics
}

private val pantographGuideTopics = listOf(
    GuideTaskTopic(
        id = "panto_load_scale",
        title = "১. নকশা লোড ও স্কেল সেট করা",
        whenToUse = "কাজের শুরুতে প্রথম (লাল) ও দ্বিতীয় (নীল) মৌজা নকশা নেওয়ার সময়।",
        icon = Icons.Filled.UploadFile,
        accentColor = SurveyNavy,
        softBg = Color(0xFFEDF4FF),
        borderColor = Color(0xFFCFE0FF),
        steps = listOf(
            "প্রথম ট্যাবে (নকশা ১) PDF বা পরিষ্কার ছবি নির্বাচন করুন।",
            "বাই ডিফল্ট স্কেল ‘১৬\" = ১ মাইল’ সেট থাকে। আপনার নকশা ৩২\", ৬৪\" বা ৮০\" হলে স্কেল অপশনে ট্যাপ করে ম্যানুয়ালি সঠিক মান বেছে নিন বা কাস্টম মান লিখুন।",
            "একইভাবে দ্বিতীয় ট্যাবে (নকশা ২) গিয়ে দ্বিতীয় মৌজা নকশা লোড করুন এবং সেটির সঠিক স্কেল দিন।",
        ),
        tip = "আসল ফুট ও শতক মাপ পেতে দুটি নকশারই স্কেল সঠিকভাবে নির্বাচন করা জরুরি।",
    ),
    GuideTaskTopic(
        id = "panto_mode_pins",
        title = "২. ২ / ৪ / ৫+ পয়েন্ট মোড ও পিন বসানো",
        whenToUse = "দুই নকশার একই সীমানা, রাস্তা বা প্লটের কোণা মিলিয়ে সুপারইম্পোজ করতে।",
        icon = Icons.Filled.MyLocation,
        accentColor = MapBlue,
        softBg = MapBlueSoftBg,
        borderColor = MapBlueBorder,
        steps = listOf(
            "উপরের মোড বার থেকে ‘২ পয়েন্ট’ (সোজা স্ক্যানের জন্য), ‘৪ পয়েন্ট’ (বাঁকা ছবির জন্য) অথবা ‘৫+ পয়েন্ট’ (ভাঁজ হওয়া/বড় সিটের ত্রুটি যাচাইয়ের জন্য) বেছে নিন।",
            "নকশা ১ জুম করে একটি নির্দিষ্ট কোণা (যেমন ত্রি-সীমানা বা রাস্তার মোড়) হলুদ ক্রসহেয়ারের একদম মাঝখানে আনুন।",
            "নিচের বাটনে চাপ দিয়ে পয়েন্ট ১ বসান। একইভাবে ২টি বা ৪টি/৫+ পয়েন্ট যতটা সম্ভব দূরের কোণগুলোতে বসান।",
            "এবার নকশা ২ ট্যাবে গিয়ে ঠিক একই কোণগুলোতে একই ক্রমে (১ → ১, ২ → ২) পয়েন্ট দিন।",
        ),
        tip = "পয়েন্টগুলো কাছাকাছি না দিয়ে নকশার বিপরীত দূরের কোণগুলোতে দিলে মেলানো অনেক বেশি নিখুঁত হয়।",
    ),
    GuideTaskTopic(
        id = "panto_auto_swap",
        title = "৩. অটো প্যান্টাগ্রাফ ও অদলবদল",
        whenToUse = "দ্রুত প্রথমিক মেলানো অথবা কোন নকশা উপরে/নিচে থাকবে তা বদলাতে।",
        icon = Icons.Filled.AutoFixHigh,
        accentColor = MapGreen,
        softBg = MapGreenSoftBg,
        borderColor = MapGreenBorder,
        steps = listOf(
            "উপরের ডানপাশের ‘অটো’ বাটনে চাপলে অ্যাপ দুই নকশা স্বয়ংক্রিয়ভাবে মিলিয়ে দেখানোর চেষ্টা করবে।",
            "নকশা ১ ও নকশা ২-এর অবস্থান অদলবদল করতে চাইলে উপরের ‘অদল’ বাটনে ট্যাপ করুন।",
            "পাশের সিট জোড়া দিতে বা ওভারল্যাপ করতে পয়েন্ট বসানোর পর প্যান্টাগ্রাফ ট্যাবে ফলাফল দেখুন।",
        ),
        tip = "‘অটো’ ফল ভালো না হলে ম্যানুয়ালি ২ বা ৪টি পয়েন্ট বসালেই সবচেয়ে নির্ভুল রেজাল্ট পাবেন।",
    ),
    GuideTaskTopic(
        id = "panto_finetune",
        title = "৪. সূক্ষ্ম সমন্বয় (Fine-Tune)",
        whenToUse = "মেলানোর পর সামান্য ডানে-বামে সরাতে, ঘোরাতে বা X/Y আলাদাভাবে মিলাতে।",
        icon = Icons.Filled.Tune,
        accentColor = MapOrange,
        softBg = MapOrangeSoftBg,
        borderColor = MapOrangeBorder,
        steps = listOf(
            "প্যান্টাগ্রাফ ট্যাবে গিয়ে ‘নকশা ২ সূক্ষ্ম সমন্বয়’ প্যানেল খুলুন।",
            "তীর/স্লাইডার দিয়ে X (ডানে-বামে), Y (উপরে-নিচে) এবং কোণ (রোটেশন) সূক্ষ্মভাবে ঠিক করুন।",
            "পুরোনো কাগজ একদিকে বেশি টেনে গেলে বা কুঁচকে গেলে ‘X/Y আলাদা’ চালু করে দৈর্ঘ্য ও প্রস্থ আলাদাভাবে মিলান।",
        ),
        tip = "প্যানেলের উপরে X, Y, কোণ ও স্কেলের লাইভ মান দেখা যায়—ভালো না লাগলে রিসেট করতে পারবেন।",
    ),
    GuideTaskTopic(
        id = "panto_layers_color",
        title = "৫. একাধিক নকশা, দাগ রঙ ও স্বচ্ছতা",
        whenToUse = "একসাথে ২টির বেশি সিট তুলনা করতে বা দাগগুলো স্পষ্টভাবে আলাদা দেখতে।",
        icon = Icons.Filled.Layers,
        accentColor = MapPurple,
        softBg = MapPurpleSoftBg,
        borderColor = MapPurpleBorder,
        steps = listOf(
            "নিচের বার থেকে ‘আরও নকশা’ বাটনে চাপ দিয়ে অতিরিক্ত নকশা/সিট যোগ করুন।",
            "প্রতিটি নকশার আলাদা রঙ (‘দাগ ১: লাল’, ‘দাগ ২: নীল’ ইত্যাদি) ও স্বচ্ছতা (অপ্যাসিটি) নিজের মতো সেট করুন।",
            "সাদা ব্যাকগ্রাউন্ড ঝাপসা মনে হলে রঙের কনট্রাস্ট বদলে দাগ পরিষ্কারভাবে ফুটিয়ে তুলুন।",
        ),
    ),
    GuideTaskTopic(
        id = "panto_measure_quality",
        title = "৬. জমি মাপা ও ত্রুটি যাচাই (QC)",
        whenToUse = "সুপারইম্পোজ নকশায় কোনো দাগের মাপ বা মেলানোর নির্ভুলতা পরীক্ষা করতে।",
        icon = Icons.Filled.Verified,
        accentColor = MapGreen,
        softBg = MapGreenSoftBg,
        borderColor = MapGreenBorder,
        steps = listOf(
            "মাপার জন্য নিচ থেকে মাপ টুল চালু করুন, ক্রসহেয়ার দাগের কোণায় এনে ‘মাপ পয়েন্ট ১ বসান’ থেকে শুরু করে সব কোণা দিন।",
            "সঠিক ফুট/শতক মাপ পেতে আগে স্কেল (১৬\"/৩২\"/৬৪\") সেট করে নিন—নাহলে শুধু px দেখাবে।",
            "‘রিপোর্ট’ বা QC রিপোর্ট খুলে GCP পয়েন্টগুলোর গরমিল/ত্রুটি পরীক্ষা করুন।",
        ),
        tip = "২ বা ৪ পয়েন্টে সমীকরণ সরাসরি মিলে যাওয়ায় ত্রুটি ০ দেখায়; আসল গরমিল ধরতে ‘৫+ পয়েন্ট’ মোড ব্যবহার করুন।",
    ),
    GuideTaskTopic(
        id = "panto_export_history",
        title = "৭. অরিজিনাল PDF এক্সপোর্ট, শেয়ার ও হিস্ট্রি",
        whenToUse = "কাজটি প্রিন্ট করতে, ক্লায়েন্টকে পাঠাতে বা পরে আবার ওপেন করতে।",
        icon = Icons.Filled.PictureAsPdf,
        accentColor = MapRed,
        softBg = MapRedSoftBg,
        borderColor = MapRedBorder,
        steps = listOf(
            "নিচের ‘রিপোর্ট’ বা এক্সপোর্ট সেন্টারে গিয়ে ‘অরিজিনাল রেজুলেশন এক্সপোর্ট ও শেয়ার’ খুলুন।",
            "‘ক্রপ অংশের A4 সার্ভে প্রতিবেদন’ দিয়ে মৌজা, জে এল, GCP টেবিল, মন্তব্য ও স্বাক্ষরসহ PDF তৈরি করুন।",
            "‘ডাউনলোড’ চাপলে Downloads/Pantograph ফোল্ডারে সেভ হবে, আর ‘WhatsApp’ চাপলে ডকুমেন্ট হিসেবে অরিজিনাল কোয়ালিটিতে যাবে।",
            "আগের কাজ ফিরে পেতে উপরের ঘড়ি (হিস্ট্রি) আইকনে ট্যাপ করুন।",
        ),
    ),
)

private val mapNokshaGuideTopics = listOf(
    GuideTaskTopic(
        id = "map_load_scale",
        title = "১. নকশা নেওয়া ও স্কেল সেট করা",
        whenToUse = "স্যাটেলাইট ম্যাপের ওপর বসানোর জন্য প্রথম মৌজা নকশা নির্বাচন করতে।",
        icon = Icons.Filled.UploadFile,
        accentColor = MapGreen,
        softBg = MapGreenSoftBg,
        borderColor = MapGreenBorder,
        steps = listOf(
            "‘নকশা নিন’ বা উপরের থ্রি-ডট মেনু (⋮) → ‘নতুন নকশা নিন / বদলান’ চাপুন।",
            "নকশার PDF বা পরিষ্কার ছবি নির্বাচন করুন।",
            "ডিফল্ট স্কেল ‘১৬\" = ১ মাইল’ থাকে। ভিন্ন স্কেল হলে ডায়ালগে বা নিচের ‘স্কেল: ১৬\"’ চিপে চাপ দিয়ে সঠিক মান (যেমন ৩২\", ৬৪\" বা কাস্টম) দিন।",
        ),
        tip = "ম্যাপে বসানোর পর আসল স্কেলের সাথে বড় অমিল থাকলে অ্যাপ নিজেই সতর্কবার্তা দেখাবে।",
    ),
    GuideTaskTopic(
        id = "map_offline_search",
        title = "২. অফলাইন Lat, Lng ও GPS লোকেশন",
        whenToUse = "ইন্টারনেট সার্চ লিমিট ছাড়াই সরাসরি নির্দিষ্ট জায়গা বা নিজের অবস্থানে যেতে।",
        icon = Icons.Filled.Search,
        accentColor = MapBlue,
        softBg = MapBlueSoftBg,
        borderColor = MapBlueBorder,
        steps = listOf(
            "উপরের ‘Lat, Lng’ সার্চ বাটনে চাপ দিয়ে বক্সটি খুলুন।",
            "যেকোনো স্থানাঙ্ক (যেমন: 22.3569, 91.7832) অথবা Google Maps থেকে কপি করা শেয়ার লিংক পেস্ট করুন—সম্পূর্ণ অফলাইনেই ম্যাপ সেই জায়গায় চলে যাবে।",
            "নিজের বর্তমান জায়গায় যেতে GPS বাটনে চাপ দিন এবং পারমিশন দিন (সবুজ নীল বিন্দু ও নির্ভুলতা মিটার দেখাবে)।",
        ),
        tip = "এই সার্চে কোনো ইন্টারনেট রিকোয়েস্ট যায় না, তাই অফলাইনেই সীমাহীনভাবে কাজ করে।",
    ),
    GuideTaskTopic(
        id = "map_georef_pins",
        title = "৩. ২ বা ৪ পয়েন্টে স্যাটেলাইটে বসানো",
        whenToUse = "নকশাকে বাস্তব জমি, রাস্তা, পুকুর বা বাড়ির সাথে ম্যাপে স্থাপন করতে।",
        icon = Icons.Filled.MyLocation,
        accentColor = SurveyNavy,
        softBg = Color(0xFFEDF4FF),
        borderColor = Color(0xFFCFE0FF),
        steps = listOf(
            "‘২ পয়েন্ট’ (সোজা স্ক্যান করা নকশা) অথবা ‘৪ পয়েন্ট’ (মোবাইলে তোলা বাঁকা ছবি) মোড বেছে নিন।",
            "নকশা পেজে জুম করে চেনা ২টি বা ৪টি কোণা (পুকুরের কোণা, রাস্তার মোড়, মসজিদ/বিল্ডিংয়ের কোণা) ক্রসহেয়ারে এনে পয়েন্ট বসান।",
            "ম্যাপ পেজে গিয়ে স্যাটেলাইট ভিউতে ঠিক একই ২টি বা ৪টি স্থানে একই ক্রমে পিন বসান।",
            "সব পিন বসলেই নকশাটি স্বয়ংক্রিয়ভাবে স্যাটেলাইট ম্যাপের ওপর বসে যাবে।",
        ),
        tip = "৪ পয়েন্ট মোডে প্রজেক্টিভ ওয়ার্প কাজ করে, তাই বাঁকা ছবিও সোজা হয়ে নিখুঁতভাবে বসে।",
    ),
    GuideTaskTopic(
        id = "map_adjust_draggable",
        title = "৪. এডজাস্ট ও সরানোযোগ্য কার্ড ব্যবহার",
        whenToUse = "ম্যাপে বসার পর নকশাকে সূক্ষ্মভাবে ডানে-বামে, উপরে-নিচে, ঘোরাতে বা ছোট-বড় করতে।",
        icon = Icons.Filled.OpenWith,
        accentColor = MapOrange,
        softBg = MapOrangeSoftBg,
        borderColor = MapOrangeBorder,
        steps = listOf(
            "নিচের বার থেকে ‘এডজাস্ট’ বাটনে চাপ দিন।",
            "ড্র্যাগ কার্ড সরানো: কার্ডটির একদম উপরের হ্যান্ডেল বা ‘এডজাস্ট’ টাইটেল বারে আঙুল ধরে ইচ্ছেমতো ডানে, বামে, উপরে বা নিচে সরিয়ে নিন—যাতে নিচের জমি পরিষ্কার দেখা যায়।",
            "হ্যান্ডেলে ডাবল-ট্যাপ করলেই কার্ডটি আবার নিচের মাঝখানে ফিরে আসবে।",
            "তীর বাটনে একবার চাপলে ১ ধাপ সরবে, আর চেপে ধরে রাখলে মসৃণভাবে নকশা সরবে। এছাড়া ‘ঘোরান (রোটেশন)’ ও ‘আকার (ছোট/বড়)’ স্লাইডার ব্যবহার করুন।",
            "ভুল হলে আনডু (Undo) করুন এবং কাজ শেষ হলে উপরের তালা আইকনে চাপ দিয়ে লেয়ারটি লক করুন।",
        ),
        tip = "লেয়ার লক করা থাকলে ভুল করে পয়েন্ট রিসেট বা নকশা সরে যাওয়ার ভয় থাকে না।",
    ),
    GuideTaskTopic(
        id = "map_layers_style",
        title = "৫. একাধিক লেয়ার (CS/SA/RS/BS), রঙ ও বর্ডার ক্লিন",
        whenToUse = "একই ম্যাপে একাধিক মৌজা বা CS/RS/BS সিট একসাথে তুলনা করতে।",
        icon = Icons.Filled.Layers,
        accentColor = MapPurple,
        softBg = MapPurpleSoftBg,
        borderColor = MapPurpleBorder,
        steps = listOf(
            "নিচের ‘লেয়ার’ বাটনে চাপ দিয়ে ‘নকশা লেয়ার ম্যানেজার’ খুলুন (সর্বোচ্চ ৫টি লেয়ার রাখা যায়)।",
            "‘+ নতুন লেয়ার যোগ করুন’ চেপে CS / SA / RS / BS বা পাশের মৌজা নকশা নিন।",
            "প্রতিটি লেয়ারের স্কেল, স্বচ্ছতা ও ‘সক্রিয় করুন (এডজাস্ট)’ আলাদাভাবে নিয়ন্ত্রণ করুন।",
            "দাগ আরও স্পষ্ট করতে ‘দাগ’ চিপ থেকে রঙ বদলান এবং চারপাশের বাড়তি সাদা/কালো প্রান্ত সরাতে ‘বর্ডার ক্লিন’ চালু করুন।",
        ),
    ),
    GuideTaskTopic(
        id = "map_measure_planning",
        title = "৬. জমি/দাগ মাপা, নাম বদল ও প্ল্যানিংয়ে পাঠানো",
        whenToUse = "স্যাটেলাইট ম্যাপ বা বসানো নকশার ওপর ক্ষেত্রফল (শতক/কাঠা/বিঘা/বর্গফুট) ও ফিতা মাপ নিতে।",
        icon = Icons.Filled.Straighten,
        accentColor = MapGreen,
        softBg = MapGreenSoftBg,
        borderColor = MapGreenBorder,
        steps = listOf(
            "উপরের সুইচ পিল থেকে ‘মাপুন’ মোডে যান (ফেরত আসতে ‘ওভারলে’ চাপুন)।",
            "জমির প্রতিটি কোণায় ট্যাপ করে পয়েন্ট বসান—তাৎক্ষণিক শতাংশ, কাঠা, বিঘা, একর ও বর্গফুট দেখা যাবে।",
            "মাপার সময়ও স্বচ্ছতা বদলে নিচের স্যাটেলাইট বা নকশা স্পষ্ট দেখতে পারবেন।",
            "প্লটের নামের ওপর ট্যাপ করে আসল দাগ নম্বর/নাম পরিবর্তন করুন।",
            "ভাগবণ্টন বা PDF রিপোর্ট করতে ডানপাশের ‘প্ল্যানিং’ বাটনে (বা উপরের ⋮ মেনু থেকে) চাপ দিন—জমি মাপা না থাকলেও সরাসরি ‘প্লট প্ল্যানিং’ স্টুডিও খোলা যাবে।",
        ),
    ),
    GuideTaskTopic(
        id = "map_kmz_history",
        title = "৭. KMZ / KML এক্সপোর্ট ও ইতিহাস সেভ",
        whenToUse = "বসানো নকশা Google Earth বা Google Maps-এ দেখতে অথবা পরে কাজ চালিয়ে যেতে।",
        icon = Icons.Filled.Public,
        accentColor = MapBlue,
        softBg = MapBlueSoftBg,
        borderColor = MapBlueBorder,
        steps = listOf(
            "উপরের থ্রি-ডট মেনু (⋮) → ‘গুগল ম্যাপ / KML / KMZ এক্সপোর্ট’ চাপুন।",
            "অ্যাপ নকশাটিকে আগে থেকেই সঠিক জায়গায় প্রি-ওয়ার্প করে নিখুঁত KMZ ফাইল তৈরি করবে।",
            "ম্যাপে ২ বা ৪ পয়েন্ট মেলালেই, দাগ রঙ/স্বচ্ছতা বদলালেই বা ‘বর্ডার ক্লিন’ করলেই কাজ স্বয়ংক্রিয়ভাবে হিস্ট্রিতে সেভ হয়ে থাকে।",
        ),
        tip = "ম্যাপে বসানো নকশা ছাড়া খালি KMZ এক্সপোর্ট করা হবে না—এক্সপোর্টের আগে নিশ্চিত করুন অন্তত একটি লেয়ার ম্যাপে বসেছে।",
    ),
)

private val plotPlanningGuideTopics = listOf(
    GuideTaskTopic(
        id = "plan_create_plot",
        title = "১. নতুন প্লট নেওয়া (বাহু ও কর্ণ দিয়ে / ড্র)",
        whenToUse = "শুরুতে একটি জমির সীমানা তৈরি করতে বা ম্যাপ থেকে আনা প্লট এডিট করতে।",
        icon = Icons.Filled.AutoAwesome,
        accentColor = MapGreen,
        softBg = MapGreenSoftBg,
        borderColor = MapGreenBorder,
        steps = listOf(
            "সবচেয়ে নিখুঁত উপায়: ‘বাহু ডিজাইন’ চাপুন, বাহুর মাপ ফুটে লিখুন। ৪ বাহুর জমিতে কর্ণ (Diagonal) দিলে ২টি ত্রিভুজে ১০০% নিখুঁত আকৃতি হবে; না দিলে ব্রহ্মগুপ্ত/সাইক্লিক সর্বোচ্চ ক্ষেত্রফল ধরে তৈরি হবে।",
            "৫ বা ৬ বাহুতে বৃত্তস্থ নিখুঁত কর্ড সলভারে প্রতিটি বাহু হুবহু মিলে যায়।",
            "দ্রুত কাজের জন্য ‘+ প্লট’ টেমপ্লেট অথবা অনিয়মিত জমির জন্য ‘ড্র মোড’ ব্যবহার করুন।",
            "অথবা ‘ম্যাপে নকশা’ থেকে মাপা দাগ সরাসরি ‘প্ল্যানিং’ বাটনে পাঠিয়েও কাজ শুরু করতে পারেন।",
        ),
    ),
    GuideTaskTopic(
        id = "plan_auto_subdivide",
        title = "২. স্মার্ট অটো ভাগবণ্টন ও রাস্তার প্রস্থ",
        whenToUse = "একটি বড় জমিকে সমানভাবে, নির্দিষ্ট শতাংশে বা পার্সেন্টে ভাগ করতে।",
        icon = Icons.Filled.GridView,
        accentColor = SurveyNavy,
        softBg = Color(0xFFEDF4FF),
        borderColor = Color(0xFFCFE0FF),
        steps = listOf(
            "প্লট নির্বাচন করে ‘ভাগবণ্টন’ বা নিচের ‘অটো বণ্টন’ বাটন চাপুন।",
            "‘১. বণ্টনের রেফারেন্স বাহু’ বেছে নিন এবং ‘সমানভাবে’, ‘পরিমাণ দিয়ে’ অথবা ‘পার্সেন্ট দিয়ে’ ভাগ ঠিক করুন (নিচে মোট মিলের যাচাই বার দেখাবে)।",
            "‘৩. রাস্তার ব্যবস্থা’ থেকে পাশে বা মাঝে রাস্তা নিয়ে ৬'/৮'/১০'/১২'/১৬' বা কাস্টম প্রস্থ সেট করুন।",
            "‘স্মার্ট প্যাটার্ন তৈরি করুন’ চাপলে ভাগের পর ±০.০১ বর্গফুট মিলের যাচাই দেখাবে।",
        ),
        tip = "মাঝে রাস্তা দিলে অসম বা বাঁকা জমিতেও আসল ক্ষেত্রফলের মাঝামাঝি বসে বাম-ডান ব্যালেন্স থাকে।",
    ),
    GuideTaskTopic(
        id = "plan_cut_split",
        title = "৩. সরাসরি কাটুন ও লাইভ কাটিং প্রিভিউ",
        whenToUse = "নিজের পছন্দমতো যেকোনো লাইন টেনে প্লটকে হাতে ২ টুকরো করতে।",
        icon = Icons.Filled.ContentCut,
        accentColor = MapRed,
        softBg = MapRedSoftBg,
        borderColor = MapRedBorder,
        steps = listOf(
            "নিচের বার থেকে ‘সরাসরি কাটুন’ অথবা ‘২-বিন্দু ভাগ’ বাটন চাপুন।",
            "১ম বিন্দুতে ট্যাপ করার পর আঙুল সরিয়ে লাল ড্যাশড কাটিং লাইনের প্রিভিউ ও কমলা ছেদবিন্দু দেখুন।",
            "২য় বিন্দুতে ট্যাপ করলেই প্লটটি ২ ভাগে ভাগ হয়ে মিলের যাচাইসহ দেখিয়ে দেবে।",
        ),
    ),
    GuideTaskTopic(
        id = "plan_edit_snap",
        title = "৪. নাম/রঙ এডিট, পুরো সরানো ও স্ন্যাপ",
        whenToUse = "যেকোনো প্লটের নাম/রঙ বদলাতে, কপি করতে বা কোণাগুলো নিখুঁতভাবে জোড়া দিতে।",
        icon = Icons.Filled.ForkRight,
        accentColor = MapBlue,
        softBg = MapBlueSoftBg,
        borderColor = MapBlueBorder,
        steps = listOf(
            "যেকোনো প্লটে ট্যাপ করলে নিচে কুইক-অ্যাকশন বার আসবে—সেখান থেকে নাম/রঙ এডিট, কপি, একক ডিলিট বা ‘পুরো সরান’ ব্যবহার করুন।",
            "কোণা টেনে জোড়া দেওয়ার সময় উপরের ‘স্ন্যাপ’ চালু রাখলে পাশের কোণায় সবুজ চুম্বক রিং দেখা দিয়ে নিখুঁতভাবে লেগে যাবে।",
            "রাস্তা আঁকতে ‘রাস্তা আঁকুন’ ও নতুন কোণা দিতে ‘বিন্দু যোগ’ ব্যবহার করুন—বাঁকা মোড়েও রাস্তার প্রস্থ সমান থাকে।",
        ),
    ),
    GuideTaskTopic(
        id = "plan_tape_diagonals",
        title = "৫. কোণ (°), দিক, কর্ণ ও ফিতা মাপ",
        whenToUse = "মাঠে মাপ মেলানোর জন্য ভেতরের কোণ, আজিমুথ দিক, কর্ণ ও দূরত্ব জানতে।",
        icon = Icons.Filled.ChangeHistory,
        accentColor = MapPurple,
        softBg = MapPurpleSoftBg,
        borderColor = MapPurpleBorder,
        steps = listOf(
            "উপরের টুলবার থেকে ‘কোণ’ চালু করলে প্রতিটি কোণার ডিগ্রি (°) এবং ‘দিক’ চালু করলে বাহুর দিক (উ/পূ/দ/প) দেখাবে।",
            "‘কর্ণ’ চালু করলে ত্রিভুজ কর্ণের দৈর্ঘ্য এবং ‘ফিতা মাপ’ দিয়ে যেকোনো দুটি বিন্দুর দূরত্ব জানা যাবে।",
            "ডানদিকের লাইভ কম্পাস আইকনে চাপ দিয়ে উত্তর দিক ঘোরানো যাবে, আর নিচের বামপাশে লাইভ স্কেল বার দেখা যাবে।",
        ),
    ),
    GuideTaskTopic(
        id = "plan_table_pdf",
        title = "৬. তালিকা, প্রজেক্ট লাইব্রেরি, CSV ও PDF",
        whenToUse = "সব প্লটের হিসাব, একাধিক প্রজেক্ট সেভ, CSV শেয়ার বা প্রিন্ট PDF তৈরি করতে।",
        icon = Icons.Filled.TableChart,
        accentColor = MapOrange,
        softBg = MapOrangeSoftBg,
        borderColor = MapOrangeBorder,
        steps = listOf(
            "‘প্লটের মাপ ও তালিকা’ ট্যাবে সার্চ ও ফিল্টার (সব/প্লট/রাস্তা) করে সব মাপ দেখুন—প্লট ও রাস্তার যোগফল আলাদা দেখানো হয়।",
            "চেকবক্সে টিক দিয়ে একসাথে একাধিক প্লট মুছতে বা আলাদা PDF করতে পারবেন; ‘CSV’ চাপলে এক্সেল ফাইল শেয়ার হবে।",
            "উপরের ফোল্ডার আইকনে একাধিক প্রজেক্ট নাম দিয়ে অফলাইনে সেভ ও ওপেন করুন, আর PDF আইকনে মৌজা/জে.এল/মন্তব্যসহ A4 প্রিন্ট রিপোর্ট তৈরি করুন।",
        ),
    ),
)

private val autoDagGuideTopics = listOf(
    GuideTaskTopic(
        id = "autodag_load_files",
        title = "১. নকশা ফাইল লোড (PDF / ছবি / TIFF)",
        whenToUse = "ফোন থেকে মৌজা নকশার ছবি, মাল্টি-পেজ PDF বা উচ্চ-রেজুলেশন TIFF খোলার সময়।",
        icon = Icons.Filled.UploadFile,
        accentColor = MapPurple,
        softBg = MapPurpleSoftBg,
        borderColor = MapPurpleBorder,
        steps = listOf(
            "‘PDF নিন’, ‘ছবি / TIFF’ বা ‘ফাইল ম্যানেজার থেকে নকশা বাছাই করুন’ বাটনে ট্যাপ করুন।",
            "মাল্টি-পেজ PDF বা TIFF হলে উপরের পেজ চিপ (< / >) দিয়ে পৃষ্ঠা বদলানো যাবে।",
            "আগের কাজ ফিরে পেতে নিচের ‘সংরক্ষিত দাগ ও পরিমাপ হিস্ট্রি’ কার্ড থেকে সার্চ করে খুলুন।",
        ),
    ),
    GuideTaskTopic(
        id = "autodag_scale_calib",
        title = "২. PDF অটো স্কেল ও কাস্টম ক্যালিব্রেশন",
        whenToUse = "নিখুঁত শতক, কাঠা, বিঘা, লিংক ও ফুটের হিসাব পাওয়ার জন্য।",
        icon = Icons.Filled.Straighten,
        accentColor = MapOrange,
        softBg = MapOrangeSoftBg,
        borderColor = MapOrangeBorder,
        steps = listOf(
            "PDF ফাইল লোড হলে অ্যাপ পৃষ্ঠার আসল সাইজ থেকে ১৬\"/৩২\"/৬৪\"/৮০\" স্কেল অনুযায়ী স্বয়ংক্রিয়ভাবে মান সেট করে (‘PDF অটো’ ব্যাজ দেখাবে)।",
            "ছবি বা ভিন্ন স্কেলের নকশায় ‘স্কেল সেট’ শিট খুলে পরিচিত দূরত্ব (যেমন ৫০/১০০/১৬৫) ও একক (লিংক/ফুট/মিটার) নির্বাচন করুন।",
            "‘স্কেল দাগ টুল দিয়ে ক্যালিব্রেট করুন’ চেপে নকশার স্কেল বার বা পরিচিত বাহুর ২ কোণায় ট্যাপ করলেই নিখুঁত স্কেল বসে যাবে।",
        ),
    ),
    GuideTaskTopic(
        id = "autodag_autofill_filter",
        title = "৩. এক ট্যাপে অটো ফিল, গ্যাপ সিল ও ফিল্টার",
        whenToUse = "ঝাপসা বা ভাঙা আইলের ভেতরে দ্রুত দাগ চিহ্নিত করতে।",
        icon = Icons.Filled.AutoFixHigh,
        accentColor = MapGreen,
        softBg = MapGreenSoftBg,
        borderColor = MapGreenBorder,
        steps = listOf(
            "‘অটো ফিল’ মোডে যেকোনো দাগের ভেতরে ট্যাপ করুন—অ্যাপ সীমানা শনাক্ত করে রঙ ও মাপ বসিয়ে দেবে।",
            "দাগের আইল সামান্য ভাঙা থাকলে ডিসপ্লে সেটিংসে ‘ভাঙা আইল জোড়া (Gap Seal)’ চালু রাখুন।",
            "হালকা স্ক্যান স্পষ্ট করতে ‘নকশা ফিল্টার’ থেকে ডকুমেন্ট স্ক্যান/হাই-কন্ট্রাস্ট বা ‘সেন্সিটিভিটি’ স্লাইডার সমন্বয় করুন।",
        ),
        tip = "ডার্ক / নাইট মোডেও ম্যাগনেটিক স্ন্যাপ ও অটো ফিল স্বয়ংক্রিয়ভাবে কাজ করে।",
    ),
    GuideTaskTopic(
        id = "autodag_vertex_edit",
        title = "৪. কোণার বিন্দু সম্পাদনা (+ যোগ / - বাদ) ও ম্যাগনিফায়ার",
        whenToUse = "অটো শনাক্ত করা দাগের কোনো কোণা সূক্ষ্মভাবে ঠিক করতে।",
        icon = Icons.Filled.Tune,
        accentColor = MapBlue,
        softBg = MapBlueSoftBg,
        borderColor = MapBlueBorder,
        steps = listOf(
            "দাগের ওপর ট্যাপ করে সিলেক্ট করলে নিচে কুইক-বার আসবে—কোণার ডট আঙুলে টেনে সরালে ম্যাগনিফায়ার লুপ ও ম্যাগনেটিক স্ন্যাপ সাহায্য করবে।",
            "নতুন কোণা দিতে ‘+ বিন্দু যোগ’ চেপে বাহুর কাছে ট্যাপ করুন।",
            "অতিরিক্ত কোণা সরাতে ‘- বিন্দু বাদ’ চেপে লাল চিহ্নিত ডটে ট্যাপ করুন (সর্বনিম্ন ৩টি বিন্দু থাকবে)।",
        ),
    ),
    GuideTaskTopic(
        id = "autodag_planning",
        title = "৫. ‘দাগ বন্টন’ ও ফিতা মাপ",
        whenToUse = "চিহ্নিত দাগ সরাসরি ভাগবণ্টন স্টুডিওতে পাঠাতে বা দ্রুত দূরত্ব মাপতে।",
        icon = Icons.Filled.GridView,
        accentColor = SurveyNavy,
        softBg = Color(0xFFEDF4FF),
        borderColor = Color(0xFFCFE0FF),
        steps = listOf(
            "সিলেক্ট করা দাগের কুইক-বার থেকে ‘দাগ বন্টন’ বাটনে চাপ দিলে আসল মাপসহ প্লটটি সরাসরি ‘প্লট প্ল্যানিং’ স্টুডিওতে খুলে যাবে।",
            "যেকোনো দুটি কোণা বা রাস্তার প্রস্থ জানতে উপরের ‘ফিতা মাপ’ মোড ব্যবহার করুন।",
            "একক বদলাতে (ফুট' ইঞ্চি\", লিংক/কড়ি, মিটার এবং শতক/কাঠা/বিঘা/একর) ডিসপ্লে সেটিংসে যান।",
        ),
    ),
    GuideTaskTopic(
        id = "autodag_export_history",
        title = "৬. PDF, CSV রিপোর্ট ও হিস্ট্রি সংরক্ষণ",
        whenToUse = "মাল্টি-পেজ A4 সার্ভে রিপোর্ট বা এক্সেল তালিকা শেয়ার করতে ও কাজ সেভ রাখতে।",
        icon = Icons.Filled.PictureAsPdf,
        accentColor = MapRed,
        softBg = MapRedSoftBg,
        borderColor = MapRedBorder,
        steps = listOf(
            "উপরের থ্রি-ডট মেনু (⋮) বা নিচের ‘রিপোর্ট’ শিট থেকে ‘উচ্চ রেজুলেশন PDF তৈরি ও শেয়ার’ করুন—সব বাহু ও কর্ণসহ স্বয়ংক্রিয়ভাবে একাধিক পৃষ্ঠায় রিপোর্ট হবে।",
            "এক্সেল বা গুগল শিটে হিসাব নিতে ‘CSV / এক্সেল রিপোর্ট শেয়ার’ ব্যবহার করুন।",
            "কাজ শেষে ‘হিস্ট্রিতে সংরক্ষণ’ চাপলে মৌজা, মালিকের নাম ও বর্তমান PDF পৃষ্ঠাসহ সংরক্ষিত থাকবে।",
        ),
    ),
)

private val mapDigitizeGuideTopics = listOf(
    GuideTaskTopic(
        id = "digitize_scan",
        title = "১. পুরো নকশা স্বয়ংক্রিয় ডিজিটালাইজেশন",
        whenToUse = "একটি PDF, JPG, PNG বা TIFF মৌজা নকশার সব দাগ একসাথে ভেক্টর বানাতে চাইলে।",
        icon = Icons.Filled.UploadFile,
        accentColor = SurveyNavy,
        softBg = MapBlueSoftBg,
        borderColor = MapBlueBorder,
        steps = listOf(
            "হোম পেজের ‘নকশা ডিজিটালাইজড’ কার্ড খুলে ফোন থেকে মৌজা নকশা নির্বাচন করুন।",
            "ওভারল্যাপিং স্মার্ট টাইল স্ক্যান চালু হয়ে পুরো নকশার সব বন্ধ প্লট নেভি নীল ভেক্টর লাইনে রূপান্তর হবে।",
            "দাগ অস্পষ্ট হলে ‘রং সেটিং’ থেকে থ্রেশহোল্ড বা ভাঙা আইল জোড়ার শক্তি বাড়িয়ে আবার স্ক্যান করুন।",
        ),
    ),
    GuideTaskTopic(
        id = "digitize_scale_review",
        title = "২. স্কেল মেলানো, অটো নম্বর ও ‘দেখে নিন’ রিভিউ",
        whenToUse = "আসল শতক/একর হিসাব নিশ্চিত করতে ও হাতে লেখা দাগ নম্বর বসাতে।",
        icon = Icons.Filled.Straighten,
        accentColor = MapGreen,
        softBg = MapGreenSoftBg,
        borderColor = MapGreenBorder,
        steps = listOf(
            "উপরের স্কেল চিপ থেকে ১৬\"/৩২\"/৪৮\" বা মিটার স্কেল নিন, অথবা ‘স্কেল-দাগ মাপুন’ দিয়ে ২ প্রান্ত মেপে ক্যালিব্রেট করুন (লিংক/ফুট/মিটার)।",
            "‘দেখে নিন’ বাটনে চাপলে সন্দেহজনক প্লটের মূল নকশার জুম ক্রপ ছবি দেখাবে—দেখে সঠিক দাগ নম্বর বসান।",
            "‘আগে-পরে’ স্লাইডার ও ‘মূল স্ক্যান’ টগল করে আসল ছবির সাথে ডিজিটাল লাইন মিলিয়ে নিন।",
        ),
    ),
    GuideTaskTopic(
        id = "digitize_edit_export",
        title = "৩. এডিট মোড, সেভ ও DXF / PDF এক্সপোর্ট",
        whenToUse = "কোণা সূক্ষ্মভাবে সরাতে, অফলাইনে সেভ রাখতে ও AutoCAD/প্রিন্ট ফাইল নিতে।",
        icon = Icons.Filled.PictureAsPdf,
        accentColor = MapOrange,
        softBg = MapOrangeSoftBg,
        borderColor = MapOrangeBorder,
        steps = listOf(
            "উপরের ‘এডিট’ বাটনে গিয়ে ম্যাগনিফায়ার লুপসহ পয়েন্ট সরানো, যোগ/মোছা ও একাধিক দাগ সিলেক্ট করুন।",
            "উপরের সেভ আইকন দিয়ে সেশন অফলাইনে সংরক্ষণ করুন এবং হিস্ট্রি আইকন থেকে পরে যেকোনো সময় খুলুন।",
            "উপরের ডাউনলোড আইকন থেকে DXF (AutoCAD ASCII), SVG, PNG, CSV অথবা প্লট সারণি ও উত্তর দিকসহ A4/A3 PDF ডাউনলোড ও শেয়ার করুন।",
        ),
    ),
)
