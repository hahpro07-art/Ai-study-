package com.example.core

/** Reader labels kept independent of persisted tool identifiers and academic output language. */
internal enum class ReaderCopy {
    DOCK_GRIP, UNDOCK, DOCK_LEFT, DOCK_RIGHT, CUSTOMIZE_DOCK, PEN_GESTURES, PAGE_SNAPSHOT, EXPLANATION_INSTRUCTIONS
}

internal fun readerCopy(label: ReaderCopy, language: AppLanguage = UiLocaleState.current): String =
    readerCopyRows.getValue(language.resolved())[label.ordinal]

private val readerCopyRows = mapOf(
    AppLanguage.AR to listOf("اضغط مطولًا لتثبيت النافذة", "اسحب للداخل لفك التثبيت", "تثبيت يسارًا", "تثبيت يمينًا", "تخصيص الشريط", "إيماءات القلم", "التقاط الصفحة", "تعليمات الشرح"),
    AppLanguage.EN to listOf("Hold to dock window", "Drag inward to undock", "Dock left", "Dock right", "Customize dock", "Pen gestures", "Capture page", "Explanation instructions"),
    AppLanguage.ZH_HANS to listOf("长按固定窗口", "向内拖动取消固定", "固定到左侧", "固定到右侧", "自定义工具栏", "手写笔手势", "截取页面", "讲解指令"),
    AppLanguage.ZH_HANT to listOf("長按固定視窗", "向內拖曳取消固定", "固定到左側", "固定到右側", "自訂工具列", "手寫筆手勢", "擷取頁面", "講解指示"),
    AppLanguage.TR to listOf("Pencereyi sabitlemek için basılı tut", "Ayırmak için içeri sürükle", "Sola sabitle", "Sağa sabitle", "Araç çubuğunu özelleştir", "Kalem hareketleri", "Sayfayı yakala", "Açıklama talimatları"),
    AppLanguage.ES to listOf("Mantén pulsado para acoplar", "Arrastra hacia dentro para desacoplar", "Acoplar a la izquierda", "Acoplar a la derecha", "Personalizar barra", "Gestos del lápiz", "Capturar página", "Instrucciones de explicación"),
    AppLanguage.PT_BR to listOf("Pressione para fixar a janela", "Arraste para dentro para soltar", "Fixar à esquerda", "Fixar à direita", "Personalizar barra", "Gestos da caneta", "Capturar página", "Instruções de explicação"),
    AppLanguage.IT to listOf("Tieni premuto per ancorare", "Trascina verso l’interno per sganciare", "Ancora a sinistra", "Ancora a destra", "Personalizza barra", "Gesti della penna", "Cattura pagina", "Istruzioni di spiegazione"),
    AppLanguage.JA to listOf("長押ししてウィンドウを固定", "内側にドラッグして解除", "左に固定", "右に固定", "ツールバーを編集", "ペンジェスチャー", "ページを撮影", "解説の指示"),
    AppLanguage.KO to listOf("길게 눌러 창 고정", "안쪽으로 끌어 고정 해제", "왼쪽에 고정", "오른쪽에 고정", "도구 모음 맞춤 설정", "펜 제스처", "페이지 캡처", "설명 지침"),
    AppLanguage.DE to listOf("Zum Andocken gedrückt halten", "Zum Lösen nach innen ziehen", "Links andocken", "Rechts andocken", "Leiste anpassen", "Stiftgesten", "Seite erfassen", "Erklärungsanweisungen"),
    AppLanguage.TH to listOf("กดค้างเพื่อยึดหน้าต่าง", "ลากเข้าด้านในเพื่อปลด", "ยึดด้านซ้าย", "ยึดด้านขวา", "ปรับแต่งแถบเครื่องมือ", "ท่าทางปากกา", "จับภาพหน้า", "คำแนะนำการอธิบาย"),
    AppLanguage.FR to listOf("Maintenir pour ancrer la fenêtre", "Glisser vers l’intérieur pour détacher", "Ancrer à gauche", "Ancrer à droite", "Personnaliser la barre", "Gestes du stylet", "Capturer la page", "Consignes d’explication"),
    AppLanguage.VI to listOf("Nhấn giữ để ghim cửa sổ", "Kéo vào trong để bỏ ghim", "Ghim bên trái", "Ghim bên phải", "Tùy chỉnh thanh công cụ", "Cử chỉ bút", "Chụp trang", "Hướng dẫn giải thích"),
    AppLanguage.PL to listOf("Przytrzymaj, aby zadokować okno", "Przeciągnij do środka, aby odłączyć", "Zadokuj po lewej", "Zadokuj po prawej", "Dostosuj pasek", "Gesty rysika", "Przechwyć stronę", "Instrukcje wyjaśniania"),
    AppLanguage.ID to listOf("Tahan untuk menambatkan jendela", "Seret ke dalam untuk melepas", "Tambatkan ke kiri", "Tambatkan ke kanan", "Sesuaikan bilah alat", "Gestur pena", "Tangkap halaman", "Petunjuk penjelasan"),
    AppLanguage.RU to listOf("Удерживайте для закрепления окна", "Потяните внутрь для открепления", "Закрепить слева", "Закрепить справа", "Настроить панель", "Жесты пера", "Снимок страницы", "Инструкции для объяснений"),
    AppLanguage.HI to listOf("विंडो को जोड़ने के लिए दबाकर रखें", "अलग करने के लिए अंदर खींचें", "बाईं ओर जोड़ें", "दाईं ओर जोड़ें", "टूलबार अनुकूलित करें", "पेन जेस्चर", "पेज कैप्चर करें", "समझाने के निर्देश"),
    AppLanguage.MS to listOf("Tekan lama untuk menambat tetingkap", "Seret ke dalam untuk melepaskan", "Tambat di kiri", "Tambat di kanan", "Sesuaikan bar alat", "Gerak isyarat pen", "Tangkap halaman", "Arahan penerangan"),
    AppLanguage.CS to listOf("Podržením ukotvíte okno", "Tažením dovnitř odpojíte", "Ukotvit vlevo", "Ukotvit vpravo", "Přizpůsobit lištu", "Gesta pera", "Zachytit stránku", "Pokyny k vysvětlení"),
    AppLanguage.NL to listOf("Houd ingedrukt om vast te zetten", "Sleep naar binnen om los te maken", "Links vastzetten", "Rechts vastzetten", "Werkbalk aanpassen", "Pengebaren", "Pagina vastleggen", "Uitleginstructies"),
    AppLanguage.UK to listOf("Утримуйте для закріплення вікна", "Перетягніть усередину, щоб відкріпити", "Закріпити ліворуч", "Закріпити праворуч", "Налаштувати панель", "Жести пера", "Знімок сторінки", "Вказівки для пояснень"),
    AppLanguage.EL to listOf("Κρατήστε πατημένο για προσάρτηση", "Σύρετε προς τα μέσα για αποσύνδεση", "Προσάρτηση αριστερά", "Προσάρτηση δεξιά", "Προσαρμογή γραμμής εργαλείων", "Χειρονομίες γραφίδας", "Λήψη σελίδας", "Οδηγίες επεξήγησης"),
    AppLanguage.DA to listOf("Hold nede for at fastgøre vinduet", "Træk indad for at frigøre", "Fastgør til venstre", "Fastgør til højre", "Tilpas værktøjslinjen", "Pennebevægelser", "Optag side", "Forklaringsinstruktioner"),
    AppLanguage.HU to listOf("Tartsa nyomva az ablak rögzítéséhez", "Húzza befelé a leválasztáshoz", "Rögzítés balra", "Rögzítés jobbra", "Eszköztár testreszabása", "Tollgesztusok", "Oldal rögzítése", "Magyarázati utasítások"),
    AppLanguage.NB to listOf("Hold inne for å feste vinduet", "Dra innover for å løsne", "Fest til venstre", "Fest til høyre", "Tilpass verktøylinjen", "Pennebevegelser", "Ta bilde av siden", "Forklaringsinstruksjoner"),
    AppLanguage.SV to listOf("Håll ned för att fästa fönstret", "Dra inåt för att lossa", "Fäst till vänster", "Fäst till höger", "Anpassa verktygsfältet", "Penngester", "Fånga sidan", "Förklaringsinstruktioner"),
    AppLanguage.FI to listOf("Kiinnitä ikkuna painamalla pitkään", "Irrota vetämällä sisäänpäin", "Kiinnitä vasemmalle", "Kiinnitä oikealle", "Mukauta työkaluriviä", "Kynäeleet", "Kaappaa sivu", "Selitysohjeet"),
    AppLanguage.RO to listOf("Ține apăsat pentru a fixa fereastra", "Trage spre interior pentru a detașa", "Fixează la stânga", "Fixează la dreapta", "Personalizează bara", "Gesturi ale stiloului", "Capturează pagina", "Instrucțiuni de explicare"),
    AppLanguage.FIL to listOf("Pindutin nang matagal para i-dock", "Hilahin paloob para alisin sa dock", "I-dock sa kaliwa", "I-dock sa kanan", "I-customize ang toolbar", "Mga galaw ng panulat", "Kunan ang pahina", "Mga tagubilin sa pagpapaliwanag")
)
