package com.example.ui.theme

data class AcasLocaleBundle(
    val code: String,
    val nativeName: String,
    val liveTab: String,
    val boardTab: String,
    val enginesTab: String,
    val toolsTab: String,
    val ghostMode: String,
    val coachReady: String,
    val bestMove: String,
    val humanReply: String,
    val floatingHud: String
)

object AcasI18n {
    val supportedLocales: List<AcasLocaleBundle> = listOf(
        AcasLocaleBundle("en", "English", "Live", "Board", "AI Lab", "Settings", "Ghost", "Coach Ready", "Best Move", "Human-style reply", "Overlay"),
        AcasLocaleBundle("es", "Español", "En Vivo", "Tablero", "IA Lab", "Ajustes", "Fantasma", "Entrenador", "Mejor Jugada", "Respuesta Maia", "Flotante"),
        AcasLocaleBundle("fr", "Français", "Direct", "Échiquier", "Lab IA", "Réglages", "Fantôme", "Coach Prêt", "Meilleur Coup", "Réponse Maia", "Superp."),
        AcasLocaleBundle("de", "Deutsch", "Live", "Brett", "KI-Lab", "Einstellungen", "Geist", "Coach Bereit", "Bester Zug", "Maia Zug", "Overlay"),
        AcasLocaleBundle("pt", "Português", "Ao Vivo", "Tabuleiro", "IA Lab", "Ajustes", "Fantasma", "Treinador", "Melhor Lance", "Lance Maia", "Flutuante"),
        AcasLocaleBundle("ru", "Русский", "Эфир", "Доска", "ИИ Лаб", "Настройки", "Призрак", "Тренер", "Лучший ход", "Ход Maia", "Оверлей"),
        AcasLocaleBundle("zh", "中文", "实时", "棋盘", "AI 核心", "设置", "隐身", "教练就绪", "最佳走法", "人类预测", "悬浮窗"),
        AcasLocaleBundle("ja", "日本語", "ライブ", "盤面", "AIラボ", "設定", "ゴースト", "コーチ待機", "最善手", "Maia予測", "オーバーレイ"),
        AcasLocaleBundle("ko", "한국어", "라이브", "체스판", "AI 랩", "설정", "고스트", "코치 준비", "최선의 수", "Maia 예측", "오버레이"),
        AcasLocaleBundle("hi", "हिन्दी", "लाइव", "बोर्ड", "AI लैब", "सेटिंग्स", "घोस्ट", "कोच तैयार", "सर्वश्रेष्ठ चाल", "Maia उत्तर", "ओवरले"),
        AcasLocaleBundle("ar", "العربية", "مباشر", "الرقعة", "مختبر AI", "الإعدادات", "شبح", "المدرب جاهز", "أفضل نقلة", "توقع Maia", "نافذة"),
        AcasLocaleBundle("tr", "Türkçe", "Canlı", "Tahta", "AI Lab", "Ayarlar", "Hayalet", "Koç Hazır", "En İyi Hamle", "Maia Tahmini", "Katman"),
        AcasLocaleBundle("pl", "Polski", "Na żywo", "Szachown.", "AI Lab", "Ustawienia", "Duch", "Trener", "Najlepszy", "Ruch Maia", "Nakładka"),
        AcasLocaleBundle("it", "Italiano", "Live", "Scacch.", "AI Lab", "Impostazioni", "Fantasma", "Coach", "Mossa Migl.", "Risposta Maia", "Overlay"),
        AcasLocaleBundle("nl", "Nederlands", "Live", "Bord", "AI Lab", "Instellingen", "Spook", "Coach", "Beste Zet", "Maia Zet", "Overlay"),
        AcasLocaleBundle("uk", "Українська", "Наживо", "Дошка", "ШІ Лаб", "Налашт.", "Привид", "Тренер", "Кращий хід", "Хід Maia", "Оверлей"),
        AcasLocaleBundle("vi", "Tiếng Việt", "Trực tiếp", "Bàn cờ", "AI Lab", "Cài đặt", "Ẩn", "Huấn luyện", "Nước hay", "Dự đoán", "Nổi"),
        AcasLocaleBundle("id", "Bahasa Indonesia", "Langsung", "Papan", "AI Lab", "Pengaturan", "Hantu", "Pelatih", "Langkah Terbaik", "Prediksi Maia", "Overlay"),
        AcasLocaleBundle("th", "ไทย", "สด", "กระดาน", "AI แล็บ", "ตั้งค่า", "ซ่อน", "โค้ชพร้อม", "ตาเดินดีสุด", "คาดการณ์", "ลอย"),
        AcasLocaleBundle("sv", "Svenska", "Live", "Bräde", "AI Lab", "Inställningar", "Spöke", "Coach", "Bästa Drag", "Maia Svar", "Överlag"),
        AcasLocaleBundle("cs", "Čeština", "Živě", "Šachov.", "AI Lab", "Nastavení", "Duch", "Trenér", "Nejlepší tah", "Tah Maia", "Překryv"),
        AcasLocaleBundle("ro", "Română", "Live", "Tablă", "AI Lab", "Setări", "Fantomă", "Antrenor", "Cea mai bună", "Răspuns Maia", "Suprap."),
        AcasLocaleBundle("hu", "Magyar", "Élő", "Tábla", "AI Lab", "Beállítások", "Szellem", "Edző", "Legjobb lépés", "Maia tipp", "Átfedés"),
        AcasLocaleBundle("el", "Ελληνικά", "Ζωντανά", "Σκακιέρα", "AI Lab", "Ρυθμίσεις", "Φάντασμα", "Προπονητής", "Καλύτερη", "Πρόβλεψη", "Επικάλ."),
        AcasLocaleBundle("fi", "Suomi", "Live", "Lauta", "AI Lab", "Asetukset", "Haamu", "Valmentaja", "Paras siirto", "Maia-arvio", "Päälle"),
        AcasLocaleBundle("da", "Dansk", "Live", "Bræt", "AI Lab", "Indstillinger", "Spøgelse", "Træner", "Bedste træk", "Maia svar", "Overlay"),
        AcasLocaleBundle("no", "Norsk", "Live", "Brett", "AI Lab", "Innstillinger", "Spøkelse", "Trener", "Beste trekk", "Maia svar", "Overlegg"),
        AcasLocaleBundle("he", "עברית", "חי", "לוח", "מעבדת AI", "הגדרות", "רוח", "מאמן", "מהלך מיטבי", "תחזית", "שכבה"),
        AcasLocaleBundle("fa", "فارسی", "زنده", "صفحه", "آزمایشگاه AI", "تنظیمات", "شبح", "مربی", "بهترین حرکت", "پیش‌بینی", "شناور"),
        AcasLocaleBundle("bn", "বাংলা", "লাইভ", "বোর্ড", "AI ল্যাব", "সেটিংস", "ঘোস্ট", "কোচ", "সেরা চাল", "Maia চাল", "ওভারলে"),
        AcasLocaleBundle("fil", "Filipino", "Live", "Board", "AI Lab", "Settings", "Ghost", "Coach", "Best Move", "Human-style reply", "Overlay")
    )

    fun bundleFor(code: String): AcasLocaleBundle =
        supportedLocales.firstOrNull { it.code == code } ?: supportedLocales.first()
}
