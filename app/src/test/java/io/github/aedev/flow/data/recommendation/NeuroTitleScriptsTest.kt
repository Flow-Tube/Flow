/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * The marks titles are judged by were set on English. Titles written in another script must fall on the
 * same side of them: made-up titles on two subjects a language, none of them from a watch history.
 */
class NeuroTitleScriptsTest {
    private val vectors = NeuroTitleVectors()

    private class Subjects(
        val food: List<String>,
        val other: List<String>,
    )

    private val byLanguage =
        mapOf(
            "English" to
                Subjects(
                    listOf("Easy chicken curry recipe", "How to make beef stew", "The best sourdough bread recipe", "One pot fried rice"),
                    listOf(
                        "Sanding an oak workbench",
                        "Dovetail joints cut by hand",
                        "Which chisel for a dovetail box",
                        "Oiling a walnut bookshelf",
                    ),
                ),
            "Arabic" to
                Subjects(
                    listOf("طريقة عمل الكبسة بطريقة سهلة", "ورق العنب خطوة بخطوة", "المقلوبة في نصف ساعة", "الكنافة مثل المطاعم"),
                    listOf(
                        "ملخص مباراة الهلال والنصر",
                        "جميع أهداف المباراة",
                        "المؤتمر الصحفي بعد المباراة",
                        "تحليل مباراة الأهلي والزمالك",
                    ),
                ),
            "Hindi" to
                Subjects(
                    listOf("पनीर बटर मसाला बनाने की विधि", "आलू पराठा आसान रेसिपी", "दाल मखनी ढाबा स्टाइल", "मसाला डोसा घर पर बनाएं"),
                    listOf(
                        "भारत बनाम पाकिस्तान मैच हाइलाइट्स",
                        "मुंबई बनाम चेन्नई आखिरी ओवर",
                        "भारत बनाम इंग्लैंड सभी विकेट",
                        "मैच का पूरा विश्लेषण",
                    ),
                ),
            "Russian" to
                Subjects(
                    listOf("Борщ простой рецепт", "Пельмени как у бабушки", "Сырники пошаговый рецепт", "Плов секреты приготовления"),
                    listOf(
                        "Лада Веста честный обзор",
                        "Тойота Камри тест-драйв",
                        "Шкода Октавия стоит ли покупать",
                        "Все проблемы Киа Рио",
                    ),
                ),
            "Korean" to
                Subjects(
                    listOf("김치찌개 황금 레시피", "된장찌개 만드는 법", "떡볶이 초간단 요리", "불고기 백종원 스타일"),
                    listOf("리그 오브 레전드 하이라이트", "발로란트 프로 경기", "배틀그라운드 초보자 가이드", "오버워치 꿀팁 모음"),
                ),
            "Japanese" to
                Subjects(
                    listOf("親子丼の簡単レシピ", "唐揚げの作り方", "カレーライスのプロの技", "肉じゃが失敗しないコツ"),
                    listOf("マインクラフト実況プレイ", "ゼルダの伝説攻略解説", "ポケモン最速クリア", "モンスターハンター初見プレイ"),
                ),
            "Greek" to
                Subjects(
                    listOf(
                        "Εύκολη συνταγή για παστίτσιο",
                        "Πώς να φτιάξετε σπιτικό ψωμί",
                        "Κοτόπουλο στον φούρνο με πατάτες",
                        "Συνταγή για μουσακά",
                    ),
                    listOf(
                        "Κριτική του νέου αυτοκινήτου",
                        "Δοκιμή στον δρόμο με το νέο SUV",
                        "Αλλαγή λαδιών στο αυτοκίνητο",
                        "Τα καλύτερα μεταχειρισμένα αυτοκίνητα",
                    ),
                ),
            "Hebrew" to
                Subjects(
                    listOf(
                        "מתכון קל ללחם ביתי",
                        "איך מכינים חומוס בבית",
                        "עוגת שוקולד בחושה",
                        "מרק עוף של סבתא",
                    ),
                    listOf(
                        "תקציר משחק הכדורגל",
                        "כל השערים של מכבי חיפה",
                        "ראיון עם המאמן אחרי המשחק",
                        "הדרבי של תל אביב",
                    ),
                ),
            "Thai" to
                Subjects(
                    listOf(
                        "วิธีทำขนมปังที่บ้านแบบง่าย",
                        "สูตรต้มยำกุ้ง",
                        "ผัดไทยกุ้งสด",
                        "แกงเขียวหวานไก่",
                    ),
                    listOf(
                        "รีวิวรถยนต์ไฟฟ้ารุ่นใหม่",
                        "ทดลองขับรถกระบะ",
                        "เปลี่ยนน้ำมันเครื่องรถยนต์",
                        "รถมือสองน่าซื้อ",
                    ),
                ),
            "Bengali" to
                Subjects(
                    listOf(
                        "সহজ উপায়ে ঘরে রুটি তৈরি",
                        "চিকেন বিরিয়ানি রেসিপি",
                        "ইলিশ মাছের ঝোল রান্না",
                        "মিষ্টি দই বানানোর রেসিপি",
                    ),
                    listOf(
                        "বাংলাদেশ বনাম ভারত ক্রিকেট ম্যাচ",
                        "শেষ ওভারের খেলা",
                        "সাকিবের সেরা ব্যাটিং",
                        "ক্রিকেট বিশ্বকাপের হাইলাইটস",
                    ),
                ),
            "Tamil" to
                Subjects(
                    listOf(
                        "சிக்கன் பிரியாணி செய்வது எப்படி",
                        "சாம்பார் செய்முறை",
                        "தோசை மாவு அரைப்பது எப்படி",
                        "மீன் குழம்பு சமையல்",
                    ),
                    listOf(
                        "இந்தியா கிரிக்கெட் போட்டி",
                        "கடைசி ஓவர் வெற்றி",
                        "சென்னை அணி கிரிக்கெட்",
                        "உலகக் கோப்பை இறுதிப் போட்டி",
                    ),
                ),
            "Telugu" to
                Subjects(
                    listOf(
                        "చికెన్ బిర్యానీ తయారీ విధానం",
                        "సాంబార్ ఎలా చేయాలి",
                        "దోశ పిండి తయారీ",
                        "చేపల పులుసు వంట",
                    ),
                    listOf(
                        "భారత్ క్రికెట్ మ్యాచ్",
                        "చివరి ఓవర్ విజయం",
                        "హైదరాబాద్ జట్టు క్రికెట్",
                        "ప్రపంచ కప్ ఫైనల్ మ్యాచ్",
                    ),
                ),
        )

    private fun read(titles: List<String>): List<FloatArray> = titles.map { checkNotNull(vectors.vector(it)) { it } }

    @Test
    fun `titles on two subjects do not read as live for each other in any script`() {
        for ((language, subjects) in byLanguage) {
            val food = read(subjects.food)
            val pairs = food.flatMap { a -> read(subjects.other).map { b -> NeuroTitleVectors.cosine(a, b) } }
            assertWithMessage(language).that(pairs.count { it >= NeuroLiveInterests.STRONG }).isEqualTo(0)
            assertWithMessage(language).that(pairs.average()).isLessThan(NeuroLiveInterests.FLOOR)
        }
    }

    @Test
    fun `interests on two subjects stay in groups of their own in any script`() {
        for ((language, subjects) in byLanguage) {
            val watched = HashMap<String, NeuroContentStore.StoredWatch>()
            val plays = HashMap<String, NeuroContentStore.StoredPlay>()
            mapOf("food" to subjects.food, "other" to subjects.other).forEach { (interest, titles) ->
                read(titles).forEachIndexed { i, vector ->
                    watched["$interest-$i"] = NeuroContentStore.StoredWatch(listOf(interest), 0.9f, 1L)
                    plays["$interest-$i"] = NeuroContentStore.StoredPlay(NeuroTitleVectors.pack(vector), 1L)
                }
            }
            val groups = NeuroTopicContexts.groups(NeuroTopicContexts.of(watched, plays), listOf("food", "other"))
            assertWithMessage(language).that(groups).containsExactly(listOf("food"), listOf("other"))
        }
    }

    @Test
    fun `a title in a script the table lacks is not read from the few words and numbers it can read`() {
        for (title in listOf(
            "როგორ გამოვაცხოთ სახლის პური 2026",
            "របៀបធ្វើនំប៉័ងនៅផ្ទះ 4K",
            "ගෙදර පාන් හදන හැටි HD",
            "ઘરે બ્રેડ બનાવવાની રીત part 2",
            "Ինչպես թխել տնական հաց 2026",
        )) {
            assertWithMessage(title).that(vectors.vector(title)).isNull()
        }
    }

    @Test
    fun `a title most of whose letters are read keeps its vector`() {
        for (title in listOf(
            "Learning Georgian in one month: ერთი ორი",
            "2026",
            "!!!",
            "Pixel 11 Pro",
            "घर पर पनीर कैसे बनाएं",
            "집에서 만드는 김치찌개 레시피",
        )) {
            assertWithMessage(title).that(vectors.vector(title)).isNotNull()
        }
    }

    @Test
    fun `a kept interest is never judged by a title that could not be read`() {
        val kept =
            NeuroLiveInterests(List(NeuroLiveInterests.MIN_PLAYS) { LivePlay(read(byLanguage.getValue("English").food)[it % 4], 1L) })
        assertThat(kept.ready).isTrue()
        assertThat(kept.isLive(vectors.vector("როგორ გამოვაცხოთ სახლის პური 2026"))).isTrue()
    }
}
