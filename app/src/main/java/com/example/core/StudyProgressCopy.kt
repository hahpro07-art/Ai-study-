package com.example.core

/** UI-only copy. These messages describe the operation, not the upstream model. */
internal data class StudyProgressCopy(val answer: String, val topics: String, val examAdvisory: String)

internal fun studyProgressCopy(language: AppLanguage): StudyProgressCopy = when (language.resolved()) {
    AppLanguage.AR -> StudyProgressCopy("جارٍ إعداد الإجابة…", "جارٍ شرح المواضيع…", "قد يكون عدد الأسئلة أقل من المطلوب لتجنب التكرار. سيستمر إنشاء الاختبار من المحتوى المتاح.")
    AppLanguage.EN -> StudyProgressCopy("Preparing your answer…", "Explaining topics…", "The exam may have fewer questions than requested to avoid repetition. Generation will continue using the available content.")
    AppLanguage.ZH_HANS -> StudyProgressCopy("正在准备答案…", "正在讲解主题…", "为避免重复，试题数量可能少于要求。将继续根据现有内容生成试题。")
    AppLanguage.ZH_HANT -> StudyProgressCopy("正在準備答案…", "正在講解主題…", "為避免重複，試題數量可能少於要求。將繼續根據現有內容生成試題。")
    AppLanguage.TR -> StudyProgressCopy("Yanıtınız hazırlanıyor…", "Konular açıklanıyor…", "Tekrarları önlemek için soru sayısı istenenden az olabilir. Mevcut içerikle sınav oluşturulmaya devam edilecek.")
    AppLanguage.ES -> StudyProgressCopy("Preparando tu respuesta…", "Explicando los temas…", "Para evitar repeticiones, el examen podría tener menos preguntas de las solicitadas. Se seguirá generando con el contenido disponible.")
    AppLanguage.PT_BR -> StudyProgressCopy("Preparando sua resposta…", "Explicando os tópicos…", "Para evitar repetições, a prova pode ter menos questões que o solicitado. A geração continuará com o conteúdo disponível.")
    AppLanguage.IT -> StudyProgressCopy("Preparazione della risposta…", "Spiegazione degli argomenti…", "Per evitare ripetizioni, il test potrebbe avere meno domande di quelle richieste. La generazione continuerà con il contenuto disponibile.")
    AppLanguage.JA -> StudyProgressCopy("回答を準備中…", "トピックを解説中…", "重複を避けるため、問題数が指定より少なくなる場合があります。利用可能な内容から問題の作成を続けます。")
    AppLanguage.KO -> StudyProgressCopy("답변 준비 중…", "주제 설명 중…", "중복을 피하기 위해 문제 수가 요청보다 적을 수 있습니다. 사용 가능한 내용으로 시험을 계속 생성합니다.")
    AppLanguage.DE -> StudyProgressCopy("Antwort wird vorbereitet…", "Themen werden erklärt…", "Um Wiederholungen zu vermeiden, kann die Prüfung weniger Fragen als angefordert enthalten. Die Erstellung wird mit den verfügbaren Inhalten fortgesetzt.")
    AppLanguage.TH -> StudyProgressCopy("กำลังเตรียมคำตอบ…", "กำลังอธิบายหัวข้อ…", "จำนวนคำถามอาจน้อยกว่าที่ขอเพื่อหลีกเลี่ยงการซ้ำ ระบบจะสร้างข้อสอบต่อจากเนื้อหาที่มี")
    AppLanguage.FR -> StudyProgressCopy("Préparation de votre réponse…", "Explication des sujets…", "Pour éviter les répétitions, le test peut comporter moins de questions que demandé. Sa création se poursuit avec le contenu disponible.")
    AppLanguage.VI -> StudyProgressCopy("Đang chuẩn bị câu trả lời…", "Đang giải thích các chủ đề…", "Để tránh trùng lặp, số câu hỏi có thể ít hơn yêu cầu. Bài kiểm tra sẽ tiếp tục được tạo từ nội dung có sẵn.")
    AppLanguage.PL -> StudyProgressCopy("Przygotowywanie odpowiedzi…", "Wyjaśnianie tematów…", "Aby uniknąć powtórzeń, test może zawierać mniej pytań niż żądano. Tworzenie będzie kontynuowane na podstawie dostępnych treści.")
    AppLanguage.ID -> StudyProgressCopy("Menyiapkan jawaban…", "Menjelaskan topik…", "Untuk menghindari pengulangan, jumlah soal mungkin lebih sedikit dari permintaan. Pembuatan ujian akan dilanjutkan dengan materi yang tersedia.")
    AppLanguage.RU -> StudyProgressCopy("Подготовка ответа…", "Объяснение тем…", "Чтобы избежать повторов, вопросов может быть меньше, чем запрошено. Создание теста продолжится по доступному материалу.")
    AppLanguage.HI -> StudyProgressCopy("उत्तर तैयार हो रहा है…", "विषयों की व्याख्या हो रही है…", "दोहराव से बचने के लिए प्रश्नों की संख्या अनुरोध से कम हो सकती है। उपलब्ध सामग्री से परीक्षा बनती रहेगी।")
    AppLanguage.MS -> StudyProgressCopy("Menyediakan jawapan…", "Menerangkan topik…", "Bilangan soalan mungkin kurang daripada yang diminta untuk mengelakkan pengulangan. Penjanaan ujian akan diteruskan dengan kandungan yang ada.")
    AppLanguage.CS -> StudyProgressCopy("Příprava odpovědi…", "Vysvětlování témat…", "Aby se otázky neopakovaly, test jich může obsahovat méně, než bylo požadováno. Tvorba bude pokračovat z dostupného obsahu.")
    AppLanguage.NL -> StudyProgressCopy("Antwoord voorbereiden…", "Onderwerpen uitleggen…", "Om herhaling te voorkomen kan de toets minder vragen bevatten dan gevraagd. De toets wordt verder gemaakt met de beschikbare inhoud.")
    AppLanguage.UK -> StudyProgressCopy("Підготовка відповіді…", "Пояснення тем…", "Щоб уникнути повторів, кількість запитань може бути меншою за запитану. Створення тесту триватиме на основі доступного матеріалу.")
    AppLanguage.EL -> StudyProgressCopy("Προετοιμασία απάντησης…", "Επεξήγηση θεμάτων…", "Για να αποφευχθούν επαναλήψεις, οι ερωτήσεις μπορεί να είναι λιγότερες από όσες ζητήθηκαν. Η δημιουργία του τεστ συνεχίζεται με το διαθέσιμο περιεχόμενο.")
    AppLanguage.DA -> StudyProgressCopy("Forbereder dit svar…", "Forklarer emner…", "For at undgå gentagelser kan testen have færre spørgsmål end ønsket. Oprettelsen fortsætter med det tilgængelige indhold.")
    AppLanguage.HU -> StudyProgressCopy("Válasz előkészítése…", "Témák magyarázata…", "Az ismétlések elkerülése érdekében a teszt kevesebb kérdést tartalmazhat a kértnél. A létrehozás a rendelkezésre álló tartalommal folytatódik.")
    AppLanguage.NB -> StudyProgressCopy("Forbereder svaret ditt…", "Forklarer emner…", "For å unngå gjentakelser kan testen få færre spørsmål enn ønsket. Opprettingen fortsetter med det tilgjengelige innholdet.")
    AppLanguage.SV -> StudyProgressCopy("Förbereder ditt svar…", "Förklarar ämnen…", "För att undvika upprepningar kan provet få färre frågor än begärt. Provet fortsätter att skapas med tillgängligt innehåll.")
    AppLanguage.FI -> StudyProgressCopy("Vastausta valmistellaan…", "Aiheita selitetään…", "Toiston välttämiseksi kokeessa voi olla pyydettyä vähemmän kysymyksiä. Kokeen luominen jatkuu käytettävissä olevasta sisällöstä.")
    AppLanguage.RO -> StudyProgressCopy("Se pregătește răspunsul…", "Se explică subiectele…", "Pentru a evita repetările, testul poate avea mai puține întrebări decât s-a cerut. Generarea va continua cu materialul disponibil.")
    AppLanguage.FIL -> StudyProgressCopy("Inihahanda ang sagot…", "Ipinapaliwanag ang mga paksa…", "Maaaring mas kaunti ang tanong kaysa hiniling upang maiwasan ang pag-uulit. Magpapatuloy ang pagbuo ng pagsusulit gamit ang magagamit na nilalaman.")
    AppLanguage.SYSTEM -> studyProgressCopy(AppLanguage.EN)
}

/** Only use for application-generated diagnostic text (never student or document content). */
internal fun neutralAiDiagnostic(message: String): String {
    val service = "Knowra"
    return message
        .replace(Regex("""(?i)\b(?:models/)?gemini[-_][\w.-]+\b"""), service)
        .replace(Regex("""(?i)\bgemini\s+\d(?:[.\d]*)(?:\s+(?:flash(?:[- ]lite)?|pro|preview|lite|tts))?\b"""), service)
        .replace(Regex("""(?i)\bgemini\b|جيميناي|جيميني|جمني"""), service)
}
