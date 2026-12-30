package com.example.core

import androidx.compose.runtime.Immutable

@Immutable
interface StudyStrings {
    val mediumLevel: String get() = "Medium"
    val mixedLevel: String get() = "Mixed"
    val multipleChoice: String get() = "Multiple Choice"
    val questionLanguage: String get() = "Question language"
    val followSystem: String get() = "Follow system language"
    val appTitle: String
    val appSubtitle: String
    val signInTitle: String
    val signInSubtitle: String
    val signInWithGoogle: String
    val signOut: String
    val offlineBanner: String
    val onlineRequiredForAi: String
    val dashboard: String
    val subjects: String
    val recentActivity: String
    val recentlyStudied: String
    val overallProgress: String
    val addSubject: String
    val addPdfsToSubject: String
    val uploadPdfs: String
    val searchSubjects: String
    val noSubjectsTitle: String
    val noSubjectsHint: String
    val noActivityYet: String
    val filesCount: (Int) -> String
    val pagesCount: (Int) -> String
    val progressLabel: (Int) -> String
    val lastReadLabel: (String, Int) -> String
    val createSubjectTitle: String
    val editSubjectTitle: String
    val subjectNameLabel: String
    val subjectDescLabel: String
    val chooseColor: String
    val chooseIcon: String
    val save: String
    val cancel: String
    val delete: String
    val rename: String
    val replaceFile: String
    val moveUp: String
    val moveDown: String
    val confirmDeleteSubject: String
    val selectTargetSubject: String
    // Workspace Tabs / Panes
    val pdfViewer: String
    val studyStudio: String
    val aiTutor: String
    val knowledgeBase: String
    val filesAndChapters: String
    val allFilesUnified: String
    val singleFileScope: String
    val showSplitView: String
    val hidePdfPane: String
    // PDF Viewer & Ingestion
    val processingPdfs: String
    val noPdfsYet: String
    val noPdfsHint: String
    val pageIndicator: (Int, Int) -> String
    val diagramDetectedBadge: String
    val ocrAppliedBadge: String
    val runVisionOcr: String
    val extractedTextDrawer: String
    val askTutorAboutPage: String
    val askTutorAboutSelection: String
    val pasteOrSelectSnippetHint: String
    val explainSelection: String
    val corruptedPdfError: String
    val passwordProtectedPdfError: String
    val ingestStageCopying: String
    val ingestStageValidating: String
    val ingestStageExtracting: String
    val ingestStageOcr: String
    val ingestStageChunking: String
    val ingestStageComplete: String
    // Knowledge Base
    val buildKnowledgeBase: String
    val rebuildKnowledgeBase: String
    val knowledgeBaseEmptyHint: String
    val unitsAndChapters: String
    val keyConcepts: String
    val crossFileRelations: String
    val duplicatesAndConflicts: String
    val scientificGlossary: String
    val jumpToPage: (String, Int) -> String
    // 11 Study Modes (including Interactive Professor Smartboard & 3D Explanation)
    val modeExplain: String
    val modeWhiteboard: String
    val modeExplain3D: String
    val modeSummary: String
    val modeSimplified: String
    val modeDetailed: String
    val modeQa: String
    val modeQuiz: String
    val modeFlashcards: String
    val modeComparison: String
    val modeExamReview: String
    val whiteboardFocusHint: String
    val whiteboardStartLecture: String
    val whiteboardPlayVoice: String
    val whiteboardPauseVoice: String
    val whiteboardReplayBoard: String
    val whiteboardBoardStep: (Int, Int) -> String
    val whiteboardProfessorLecturing: String
    val whiteboardProfessorWaiting: String
    val whiteboardShowAllText: String
    val whiteboardLiveAdditionsTitle: String
    val whiteboardCheckpointTitle: String
    val whiteboardShowHint: String
    val whiteboardAnswerTab: String
    val whiteboardAskTab: String
    val whiteboardAnswerInputHint: String
    val whiteboardAskInputHint: String
    val whiteboardMicListening: String
    val whiteboardMicPermissionDenied: String
    val whiteboardProfessorThinking: String
    val whiteboardVerdictCorrect: String
    val whiteboardVerdictPartial: String
    val whiteboardVerdictCorrection: String
    val whiteboardVerdictAnswered: String
    val whiteboardContinueNextBoard: String
    val whiteboardFollowUpLabel: String
    val whiteboardLectureTakeaway: String
    val whiteboardDiagramTitle: String
    val generateNow: String
    val regenerate: String
    val savedOfflineBadge: String
    val generatingWithAi: String
    val geminiEngineBadge: String
    val comparisonFocusHint: String
    val explain3DFocusHint: String
    val explain3DDragHint: String
    val explain3DStepLabel: (Int, Int) -> String
    val explain3DComponentsLabel: String
    val explain3DAutoRotate: String
    val explain3DResetView: String
    val explain3DPrevStep: String
    val explain3DNextStep: String
    // Quiz
    val generateQuiz: String
    val quizQuestionCount: String
    val submitQuiz: String
    val quizScoreTitle: (Int, Int, Int) -> String
    val quizCorrect: String
    val quizIncorrect: String
    val quizShortAnswerHint: String
    val quizModelAnswer: String
    val quizHistory: String
    val retakeQuiz: String
    // Flashcards
    val generateFlashcards: String
    val tapToFlip: String
    val markMastered: String
    val needsReview: String
    val masteredCount: (Int, Int) -> String
    val cardProgress: (Int, Int) -> String
    // AI Tutor
    val tutorWelcome: String
    val tutorInputHint: String
    val send: String
    val clearSnippet: String
    val selectedSnippetLabel: String
    val quickPromptSimplify: String
    val quickPromptExample: String
    val quickPromptCompare: String
    val quickPromptKeyPoints: String
    val citationsLabel: String
    val toggleTheme: String
    val toggleLanguage: String
    val retry: String
    // Gemini Engine & Usage Monitor
    val aiEngineTitle: String
    val aiUsageSummaryTitle: String
    val aiSwitchModelTitle: String
    val aiTotalTokensLabel: String
    val aiTotalRequestsLabel: String
    val aiInputTokensLabel: String
    val aiOutputTokensLabel: String
    val aiLastRequestLabel: String
    val aiNoUsageYet: String
    val aiFreeTierBadge: String
    val aiBlazeTierBadge: String
    val aiActiveBadge: String
    val aiResetUsage: String
    val aiUsageFooterNote: String
    val aiModelUsageLine: (Long, String) -> String
    val aiCacheHitsLabel: String
    val aiMetadataUnavailable: String
    val aiOperationLogsTitle: String
    val aiNoOperationLogsYet: String
    val aiCachedBadge: String
    val aiReusedBadge: String
    val aiRetriedBadge: String
    val done: String
    // Solvely Platform 5-Tab Navigation
    val navHome: String
    val navSolver: String
    val navMaterials: String
    val navTools: String
    val navSettings: String
    val uploadMaterials: String
    // AI Homework Solver
    val solverTitle: String
    val solverSubtitle: String
    val solverTakePhoto: String
    val solverPickGallery: String
    val solverProblemHint: String
    val solverSolveButton: String
    val solverSolving: String
    val solverRecognizedLabel: String
    val solverFormulaLabel: String
    val solverStepsLabel: String
    val solverFinalAnswerLabel: String
    val solverAltMethodLabel: String
    val solverFollowUpHint: String
    val solverHistoryTitle: String
    val solverNoHistory: String
    val solverCameraDenied: String
    val solverClearPhoto: String
    val solverNewProblem: String
    // Study Tools: Timed Exam Lab + SM-2 + Weak-Topic Analytics
    val toolsTitle: String
    val toolsTabExam: String
    val toolsTabFlashcards: String
    val toolsTabAnalytics: String
    val examSelectSubject: String
    val examStartTimed: String
    val examDifficultyLabel: String
    val examTimerLabel: String
    val examUntimed: String
    val examMinutesLabel: (Int) -> String
    val examFeedbackLabel: String
    val examFeedbackImmediate: String
    val examFeedbackEnd: String
    val examTimeRemaining: String
    val examTimeUp: String
    val examWeakTopicsFound: String
    val examPracticeWeakTopics: String
    val examGenerateRevisionPlan: String
    val examRevisionPlanTitle: String
    val examMatchInstruction: String
    val examFillBlankHint: String
    val sm2DueToday: (Int) -> String
    val sm2AllCaughtUp: String
    val sm2Again: String
    val sm2Hard: String
    val sm2Good: String
    val sm2Easy: String
    val sm2NextReviewDays: (Int) -> String
    val analyticsNoData: String
    val analyticsWeakBadge: String
    val analyticsMasteredBadge: String
    val analyticsWeakPulseTitle: String
    // AI Tutor Teaching Style & Settings
    val tutorStyleLabel: String
    val settingsTitle: String
    val settingsAccountSection: String
    val settingsAiSection: String
    val settingsAppearanceSection: String
    val settingsGuestStatus: String
    val settingsSignedInStatus: (String) -> String
    val settingsManageAccount: String
    val settingsManageGemini: String
    val homeQuickSnapSolve: String
    val homeQuickSmartboard: String
    val homeQuickExamLab: String
    val homeContinueLearning: String
}

fun stringsFor(language: AppLanguage): StudyStrings = when (val locale = language.resolved()) {
    AppLanguage.AR -> ArabicStrings
    AppLanguage.EN -> EnglishStrings
    else -> completeUi.getValue(locale).value
}

private val ArabicStrings: StudyStrings = object : StudyStrings {
    override val questionLanguage = "لغة الأسئلة"
    override val followSystem = "اتّباع لغة الجهاز"
    override val appTitle = "Knowra"
    override val appSubtitle = "منصة الدراسة الذكية"
    override val signInTitle = "مرحباً بك في Knowra"
    override val signInSubtitle = "حوّل محاضراتك وملفات PDF إلى بيئة تعليمية متكاملة مع مدرّس ذكي وملخصات واختبارات وبطاقات محفوظة دائماً."
    override val signInWithGoogle = "تسجيل الدخول عبر Google"
    override val signOut = "تسجيل الخروج"
    override val offlineBanner = "وضع عدم الاتصال — يمكنك استعراض ملفاتك والملخصات المحفوظة؛ تتطلب وظائف الذكاء الاصطناعي اتصالاً بالإنترنت."
    override val onlineRequiredForAi = "تتطلب هذه الوظيفة اتصالاً بالإنترنت للتواصل مع الذكاء الاصطناعي."
    override val dashboard = "لوحة التحكم"
    override val subjects = "المواد الدراسية"
    override val recentActivity = "آخر نشاط دراسي"
    override val recentlyStudied = "آخر المواد التي تمت دراستها"
    override val overallProgress = "نسبة الإنجاز الكلية"
    override val addSubject = "إضافة مادة جديدة"
    override val addPdfsToSubject = "رفع ملفات PDF لمادة"
    override val uploadPdfs = "رفع ملفات PDF"
    override val searchSubjects = "ابحث في المواد الدراسية..."
    override val noSubjectsTitle = "ابدأ رحلتك الدراسية الذكية"
    override val noSubjectsHint = "أنشئ مادتك الأولى وارفع ملفات المحاضرات PDF لتحويلها إلى شرح وملخصات واختبارات تفاعلية."
    override val noActivityYet = "لا يوجد نشاط دراسي بعد. ارفع ملف PDF أو ابدأ جلسة دراسة."
    override val filesCount: (Int) -> String = { n -> "$n ملفات" }
    override val pagesCount: (Int) -> String = { n -> "$n صفحة" }
    override val progressLabel: (Int) -> String = { p -> "$p% إنجاز" }
    override val lastReadLabel: (String, Int) -> String = { file, page -> "آخر قراءة: $file • ص $page" }
    override val createSubjectTitle = "إنشاء مادة دراسية جديدة"
    override val editSubjectTitle = "تعديل المادة الدراسية"
    override val subjectNameLabel = "اسم المادة (مثال: الكيمياء الحيوية)"
    override val subjectDescLabel = "وصف مختصر أو الفصل الدراسي (اختياري)"
    override val chooseColor = "لون المادة"
    override val chooseIcon = "أيقونة المادة"
    override val save = "حفظ"
    override val cancel = "إلغاء"
    override val delete = "حذف"
    override val rename = "إعادة تسمية"
    override val replaceFile = "استبدال الملف"
    override val moveUp = "تحريك لأعلى"
    override val moveDown = "تحريك لأسفل"
    override val confirmDeleteSubject = "هل تريد حذف هذه المادة وجميع ملفاتها المحلية وتحليلاتها؟"
    override val selectTargetSubject = "اختر المادة لإضافة ملفات PDF إليها"
    override val pdfViewer = "عارض PDF"
    override val studyStudio = "طرق الدراسة"
    override val aiTutor = "المدرّس الذكي"
    override val knowledgeBase = "المواضيع"
    override val filesAndChapters = "الملفات والفصول"
    override val allFilesUnified = "جميع الملفات (مصدر موحّد)"
    override val singleFileScope = "الملف المحدد فقط"
    override val showSplitView = "تقسيم الشاشة"
    override val hidePdfPane = "إخفاء PDF"
    override val processingPdfs = "جاري معالجة ملفات PDF..."
    override val noPdfsYet = "لم يتم رفع ملفات PDF لهذه المادة بعد"
    override val noPdfsHint = "ارفع ملفاً واحداً أو عدة ملفات PDF معاً لاستخراج المواضيع والبدء بالدراسة الذكية."
    override val pageIndicator: (Int, Int) -> String = { curr, total -> "صفحة $curr من $total" }
    override val diagramDetectedBadge = "مخطط / صورة علمية"
    override val ocrAppliedBadge = "تم التحليل البصري OCR"
    override val runVisionOcr = "تحليل بصري OCR للصفحة"
    override val extractedTextDrawer = "النص المستخرج وتحديد جزء للشرح"
    override val askTutorAboutPage = "اشرح هذه الصفحة"
    override val askTutorAboutSelection = "اسأل المدرّس عن المحدد"
    override val pasteOrSelectSnippetHint = "حدد أو عدّل النص من هذه الصفحة لطلب شرحه مباشرة..."
    override val explainSelection = "اشرح الجزء المحدد"
    override val corruptedPdfError = "الملف تالف أو غير صالح كملف PDF."
    override val passwordProtectedPdfError = "الملف محمي بكلمة مرور ولا يمكن فتحه حالياً."
    override val ingestStageCopying = "نسخ الملف محلياً..."
    override val ingestStageValidating = "التحقق من سلامة PDF..."
    override val ingestStageExtracting = "استخراج النصوص والعناوين والمخططات..."
    override val ingestStageOcr = "تشغيل OCR البصري للصفحات المصورة..."
    override val ingestStageChunking = "تقسيم المحتوى وبناء فهرس RAG..."
    override val ingestStageComplete = "اكتملت المعالجة بنجاح"
    override val buildKnowledgeBase = "استخراج المواضيع"
    override val rebuildKnowledgeBase = "تحديث المواضيع"
    override val knowledgeBaseEmptyHint = "اضغط على «استخراج المواضيع» لاستخراج الوحدات والمفاهيم والعلاقات بين الملفات والمتناقضات والمصطلحات العلمية."
    override val unitsAndChapters = "الوحدات والفصول المرتبة"
    override val keyConcepts = "المفاهيم والتعريفات الرئيسية"
    override val crossFileRelations = "العلاقات والروابط بين الملفات"
    override val duplicatesAndConflicts = "المعلومات المتكررة والمتعارضة"
    override val scientificGlossary = "المصطلحات العلمية المهمة"
    override val jumpToPage: (String, Int) -> String = { file, page -> "$file • ص $page" }
    override val modeExplain = "شرح المادة"
    override val modeWhiteboard = "الأستاذ على اللوح"
    override val modeExplain3D = "شرح ثلاثي الأبعاد 3D"
    override val modeSummary = "الملخص الذكي"
    override val modeSimplified = "شرح مبسط"
    override val modeDetailed = "الدراسة التفصيلية"
    override val modeQa = "الأسئلة والأجوبة"
    override val modeQuiz = "الاختبارات"
    override val modeFlashcards = "البطاقات التعليمية"
    override val modeComparison = "المقارنة"
    override val modeExamReview = "المراجعة قبل الامتحان"
    override val whiteboardFocusHint = "اشرح المادة كاملة (اتركه فارغاً) أو اكتب جزئية محددة (مثال: جهد الفعل)"
    override val whiteboardStartLecture = "ابدأ الشرح على اللوح"
    override val whiteboardPlayVoice = "تشغيل صوت الأستاذ"
    override val whiteboardPauseVoice = "إيقاف مؤقت"
    override val whiteboardReplayBoard = "إعادة الشرح"
    override val whiteboardBoardStep: (Int, Int) -> String = { cur, tot -> "لوح $cur من $tot" }
    override val whiteboardProfessorLecturing = "الأستاذ يشرح ويكتب على اللوح..."
    override val whiteboardProfessorWaiting = "بانتظار تفاعلك مع الأستاذ"
    override val whiteboardShowAllText = "إظهار اللوح كاملاً"
    override val whiteboardLiveAdditionsTitle = "إضافات وتوضيحات الأستاذ المباشرة"
    override val whiteboardCheckpointTitle = "سؤال الأستاذ لك"
    override val whiteboardShowHint = "تلميح الأستاذ"
    override val whiteboardAnswerTab = "أجب على الأستاذ"
    override val whiteboardAskTab = "اسأل الأستاذ عن اللوح"
    override val whiteboardAnswerInputHint = "اكتب إجابتك أو اضغط على الميكروفون للتحدث..."
    override val whiteboardAskInputHint = "اسأل الأستاذ عن أي نقطة على اللوح..."
    override val whiteboardMicListening = "الأستاذ يستمع إليك الآن... تحدث بوضوح"
    override val whiteboardMicPermissionDenied = "تم رفض إذن الميكروفون — يمكنك الكتابة للأستاذ مباشرة."
    override val whiteboardProfessorThinking = "الأستاذ يراجع إجابتك ويكتب الرد على اللوح..."
    override val whiteboardVerdictCorrect = "إجابة ممتازة"
    override val whiteboardVerdictPartial = "قريب جداً — توضيح إضافي"
    override val whiteboardVerdictCorrection = "لنصحّح الفكرة معاً"
    override val whiteboardVerdictAnswered = "إجابة الأستاذ"
    override val whiteboardContinueNextBoard = "متابعة للوح التالي"
    override val whiteboardFollowUpLabel = "سؤال متابعة من الأستاذ:"
    override val whiteboardLectureTakeaway = "الخلاصة النهائية من الأستاذ"
    override val whiteboardDiagramTitle = "مخطط تفاعلي على اللوح"
    override val generateNow = "توليد عبر Gemini AI"
    override val regenerate = "إعادة الشرح عبر Gemini"
    override val savedOfflineBadge = "محفوظ للعمل دون اتصال"
    override val generatingWithAi = "جيميناي (Gemini AI) يقرأ ملفات PDF ويشرح المادة الآن..."
    override val geminiEngineBadge = "مدعوم بـ Google Gemini AI"
    override val comparisonFocusHint = "موضوع المقارنة (اختياري، مثال: الانقسام المتساوي والمنصف)"
    override val explain3DFocusHint = "موضوع الشرح ثلاثي الأبعاد (اختياري، مثال: جهد الفعل أو الخلية العصبية)"
    override val explain3DDragHint = "اسحب للتدوير 360° • اضغط على أي جزء لشرحه"
    override val explain3DStepLabel: (Int, Int) -> String = { cur, tot -> "الخطوة $cur من $tot" }
    override val explain3DComponentsLabel = "مكوّنات النموذج ثلاثي الأبعاد"
    override val explain3DAutoRotate = "دوران تلقائي"
    override val explain3DResetView = "إعادة الضبط"
    override val explain3DPrevStep = "السابق"
    override val explain3DNextStep = "التالي"
    override val generateQuiz = "إنشاء اختبار تفاعلي"
    override val quizQuestionCount = "عدد الأسئلة"
    override val submitQuiz = "تصحيح الاختبار"
    override val quizScoreTitle: (Int, Int, Int) -> String = { score, total, pct -> "النتيجة: $score من $total ($pct%)" }
    override val quizCorrect = "إجابة صحيحة"
    override val quizIncorrect = "إجابة غير صحيحة"
    override val quizShortAnswerHint = "اكتب إجابتك المختصرة هنا..."
    override val quizModelAnswer = "الإجابة النموذجية والشرح:"
    override val quizHistory = "سجل الاختبارات السابقة"
    override val retakeQuiz = "اختبار جديد"
    override val generateFlashcards = "توليد بطاقات تعليمية"
    override val tapToFlip = "اضغط لقلب البطاقة"
    override val markMastered = "أحفظها جيداً"
    override val needsReview = "تحتاج مراجعة"
    override val masteredCount: (Int, Int) -> String = { m, t -> "تم إتقان $m من $t بطاقة" }
    override val cardProgress: (Int, Int) -> String = { idx, total -> "بطاقة $idx من $total" }
    override val tutorWelcome = "أنا مدرّسك الذكي لهذه المادة. اسألني أي سؤال وسأجيبك اعتماداً على ملفاتك مع ذكر اسم الملف ورقم الصفحة بدقة."
    override val tutorInputHint = "اسأل المدرّس عن أي مفهوم أو ملف أو صفحة..."
    override val send = "إرسال"
    override val clearSnippet = "إزالة النص المحدد"
    override val selectedSnippetLabel = "نص محدد من الصفحة:"
    override val quickPromptSimplify = "اشرح بأسلوب مبسط"
    override val quickPromptExample = "أعطني مثالاً عملياً"
    override val quickPromptCompare = "قارن بين أهم مفهومين"
    override val quickPromptKeyPoints = "أهم نقاط الامتحان"
    override val citationsLabel = "المراجع (اضغط للانتقال للصفحة):"
    override val toggleTheme = "تبديل المظهر"
    override val toggleLanguage = "EN / عربي"
    override val retry = "إعادة المحاولة"
    override val aiEngineTitle = "محرك الذكاء الاصطناعي والمزودين"
    override val aiUsageSummaryTitle = "إحصائيات الاستهلاك المباشرة"
    override val aiSwitchModelTitle = "اختر المزود والنموذج للعمل عليه"
    override val aiTotalTokensLabel = "إجمالي التوكنز"
    override val aiTotalRequestsLabel = "عدد الطلبات"
    override val aiInputTokensLabel = "المدخلات (Input)"
    override val aiOutputTokensLabel = "المخرجات (Output)"
    override val aiLastRequestLabel = "آخر عملية ناجحة"
    override val aiNoUsageYet = "لم يتم تسجيل طلبات ذكاء اصطناعي بعد في هذه الجلسة."
    override val aiFreeTierBadge = "مجاني"
    override val aiBlazeTierBadge = "مفتاح API"
    override val aiActiveBadge = "نشط الآن"
    override val aiResetUsage = "تصفير العداد"
    override val aiUsageFooterNote = "تُحتسب بيانات الاستخدام تلقائياً من استجابات Gemini."
    override val aiModelUsageLine: (Long, String) -> String = { reqs, toks -> "$reqs طلب • $toks توكن" }
    override val aiCacheHitsLabel = "من الكاش (0 طلب)"
    override val aiMetadataUnavailable = "غير متاح (usageMetadata غائب)"
    override val aiOperationLogsTitle = "سجل العمليات الفعلي (Per-Operation Logs)"
    override val aiNoOperationLogsYet = "لا توجد عمليات مسجّلة بعد."
    override val aiCachedBadge = "من الكاش"
    override val aiReusedBadge = "إعادة استخدام"
    override val aiRetriedBadge = "إعادة محاولة"
    override val done = "تم"
    override val navHome = "الرئيسية"
    override val navSolver = "حل المسائل"
    override val navMaterials = "موادي"
    override val navTools = "أدوات الدراسة"
    override val navSettings = "الإعدادات"
    override val uploadMaterials = "رفع ملفات (PDF, Word, PPT, صور)"
    override val solverTitle = "حل المسائل بالذكاء الاصطناعي"
    override val solverSubtitle = "صوّر مسألة بخط اليد أو مطبوعة، أو اكتبها لنشرح لك الحل خطوة بخطوة مع القوانين والرسم."
    override val solverTakePhoto = "تصوير بالكاميرا"
    override val solverPickGallery = "اختيار صورة"
    override val solverProblemHint = "اكتب أو الصق المسألة هنا (رياضيات، فيزياء، كيمياء، أحياء...)"
    override val solverSolveButton = "حل المسألة خطوة بخطوة"
    override val solverSolving = "جاري تحليل المسألة وشرح خطوات الحل..."
    override val solverRecognizedLabel = "المسألة المستخرجة"
    override val solverFormulaLabel = "القانون / المفهوم الأساسي"
    override val solverStepsLabel = "خطوات الحل المفصّلة"
    override val solverFinalAnswerLabel = "الإجابة النهائية"
    override val solverAltMethodLabel = "طريقة بديلة / تحقق سريع"
    override val solverFollowUpHint = "اسأل سؤال متابعة حول أي خطوة في الحل..."
    override val solverHistoryTitle = "المسائل المحلولة سابقاً"
    override val solverNoHistory = "لم تحل أي مسألة بعد. جرّب تصوير أو كتابة أول مسألة!"
    override val solverCameraDenied = "تم رفض إذن الكاميرا — يمكنك اختيار صورة من المعرض أو كتابة المسألة مباشرة."
    override val solverClearPhoto = "إزالة الصورة"
    override val solverNewProblem = "مسألة جديدة"
    override val toolsTitle = "مختبر وأدوات الدراسة"
    override val toolsTabExam = "الامتحان الموقوت"
    override val toolsTabFlashcards = "التكرار المتباعد"
    override val toolsTabAnalytics = "نقاط الضعف"
    override val examSelectSubject = "اختر المادة للامتحان"
    override val examStartTimed = "بدء الامتحان الآن"
    override val examDifficultyLabel = "مستوى الصعوبة"
    override val examTimerLabel = "مدة الامتحان"
    override val examUntimed = "مفتوح"
    override val examMinutesLabel: (Int) -> String = { m -> "$m د" }
    override val examFeedbackLabel = "طريقة التصحيح"
    override val examFeedbackImmediate = "تصحيح فوري"
    override val examFeedbackEnd = "في النهاية"
    override val examTimeRemaining = "الوقت المتبقي"
    override val examTimeUp = "انتهى الوقت — تم تسليم الامتحان تلقائياً"
    override val examWeakTopicsFound = "نقاط الضعف المكتشفة (أقل من 70%)"
    override val examPracticeWeakTopics = "تدريب مركّز على نقاط الضعف"
    override val examGenerateRevisionPlan = "إنشاء خطة مراجعة ذكية"
    override val examRevisionPlanTitle = "خطة المراجعة الشخصية بالذكاء الاصطناعي"
    override val examMatchInstruction = "اختر المقابل الصحيح لكل عنصر:"
    override val examFillBlankHint = "اكتب الكلمة أو المصطلح الناقص..."
    override val sm2DueToday: (Int) -> String = { n -> "$n بطاقة مستحقة اليوم" }
    override val sm2AllCaughtUp = "رائع! أكملت جميع البطاقات المستحقة حالياً."
    override val sm2Again = "مرة أخرى"
    override val sm2Hard = "صعب"
    override val sm2Good = "جيد"
    override val sm2Easy = "سهل"
    override val sm2NextReviewDays: (Int) -> String = { d -> if (d <= 0) "اليوم" else if (d == 1) "غداً" else "بعد $d أيام" }
    override val analyticsNoData = "أكمل أول اختبار موقوت ليتم تحليل نقاط قوتك وضعفك تلقائياً."
    override val analyticsWeakBadge = "تحتاج تقوية"
    override val analyticsMasteredBadge = "متقَن"
    override val analyticsWeakPulseTitle = "مواضيع تحتاج مراجعة سريعة"
    override val tutorStyleLabel = "أسلوب الشرح"
    override val settingsTitle = "الإعدادات والملف الشخصي"
    override val settingsAccountSection = "الحساب والمزامنة السحابية (اختياري)"
    override val settingsAiSection = "محرك الذكاء الاصطناعي ومفتاح Gemini"
    override val settingsAppearanceSection = "المظهر واللغة"
    override val settingsGuestStatus = "الوضع المحلي (يعمل بالكامل دون تسجيل دخول)"
    override val settingsSignedInStatus: (String) -> String = { email -> "متصل عبر Google: $email" }
    override val settingsManageAccount = "إدارة حساب Google"
    override val settingsManageGemini = "إعداد نموذج Gemini ومفتاح API"
    override val homeQuickSnapSolve = "صوّر وحل مسألة"
    override val homeQuickSmartboard = "الأستاذ على اللوح"
    override val homeQuickExamLab = "امتحان موقوت"
    override val homeContinueLearning = "متابعة الدراسة"
}

private val EnglishStrings: StudyStrings = object : StudyStrings {
    override val appTitle = "Knowra"
    override val appSubtitle = "Smart Study Platform"
    override val signInTitle = "Welcome to Knowra"
    override val signInSubtitle = "Transform your PDF lectures into an interactive study workspace with cited AI tutoring, summaries, quizzes, and flashcards synced permanently."
    override val signInWithGoogle = "Sign in with Google"
    override val signOut = "Sign Out"
    override val offlineBanner = "Offline mode — browse your PDFs and saved study guides; AI generation requires an internet connection."
    override val onlineRequiredForAi = "An internet connection is required for AI features."
    override val dashboard = "Dashboard"
    override val subjects = "Study Subjects"
    override val recentActivity = "Recent Activity"
    override val recentlyStudied = "Recently Studied"
    override val overallProgress = "Overall Mastery"
    override val addSubject = "New Subject"
    override val addPdfsToSubject = "Add PDFs to Subject"
    override val uploadPdfs = "Upload PDFs"
    override val searchSubjects = "Search subjects..."
    override val noSubjectsTitle = "Build Your Smart Library"
    override val noSubjectsHint = "Create your first subject and upload PDF lectures to unlock structured explanations, quizzes, flashcards, and a cited AI tutor."
    override val noActivityYet = "No study activity yet. Upload a PDF or start a study session."
    override val filesCount: (Int) -> String = { n -> "$n files" }
    override val pagesCount: (Int) -> String = { n -> "$n pages" }
    override val progressLabel: (Int) -> String = { p -> "$p% complete" }
    override val lastReadLabel: (String, Int) -> String = { file, page -> "Last read: $file • ${uiLabel("Page", locale)} $page" }
    override val createSubjectTitle = "Create New Subject"
    override val editSubjectTitle = "Edit Subject"
    override val subjectNameLabel = "Subject name (e.g., Medical Physics)"
    override val subjectDescLabel = "Short description or semester (optional)"
    override val chooseColor = "Accent Color"
    override val chooseIcon = "Subject Icon"
    override val save = "Save"
    override val cancel = "Cancel"
    override val delete = "Delete"
    override val rename = "Rename"
    override val replaceFile = "Replace File"
    override val moveUp = "Move Up"
    override val moveDown = "Move Down"
    override val confirmDeleteSubject = "Delete this subject along with its local PDF files and saved study guides?"
    override val selectTargetSubject = "Select a subject to add PDF files"
    override val pdfViewer = "PDF Viewer"
    override val studyStudio = "Study Modes"
    override val aiTutor = "AI Tutor"
    override val knowledgeBase = "Topics"
    override val filesAndChapters = "Files & Chapters"
    override val allFilesUnified = "All Files (Unified Source)"
    override val singleFileScope = "Current File Only"
    override val showSplitView = "Split Screen"
    override val hidePdfPane = "Hide PDF"
    override val processingPdfs = "Processing PDF files..."
    override val noPdfsYet = "No PDFs uploaded for this subject yet"
    override val noPdfsHint = "Upload one or multiple PDFs at once to build your topics."
    override val pageIndicator: (Int, Int) -> String = { curr, total -> "Page $curr of $total" }
    override val diagramDetectedBadge = "Diagram / Figure"
    override val ocrAppliedBadge = "Vision OCR Applied"
    override val runVisionOcr = "Run Vision OCR on Page"
    override val extractedTextDrawer = "Extracted Text & Snippet Selection"
    override val askTutorAboutPage = "Explain This Page"
    override val askTutorAboutSelection = "Ask Tutor About Selection"
    override val pasteOrSelectSnippetHint = "Select or refine text from this page to ask the tutor..."
    override val explainSelection = "Explain Selected Text"
    override val corruptedPdfError = "The PDF file appears corrupted or invalid."
    override val passwordProtectedPdfError = "This PDF is password-protected and cannot be opened."
    override val ingestStageCopying = "Copying PDF locally..."
    override val ingestStageValidating = "Validating PDF structure..."
    override val ingestStageExtracting = "Extracting text, headings & diagrams..."
    override val ingestStageOcr = "Running Vision OCR on scanned pages..."
    override val ingestStageChunking = "Chunking & indexing for RAG retrieval..."
    override val ingestStageComplete = "Processing complete"
    override val buildKnowledgeBase = "Extract Topics"
    override val rebuildKnowledgeBase = "Refresh Topics"
    override val knowledgeBaseEmptyHint = "Tap 'Extract Topics' to extract units, definitions, cross-file links, conflicts, and scientific glossary."
    override val unitsAndChapters = "Organized Units & Chapters"
    override val keyConcepts = "Key Concepts & Definitions"
    override val crossFileRelations = "Cross-File Connections"
    override val duplicatesAndConflicts = "Repeated & Conflicting Info"
    override val scientificGlossary = "Scientific Terminology"
    override val jumpToPage: (String, Int) -> String = { file, page -> "$file • ${uiLabel("Page", locale)} $page" }
    override val modeExplain = "Guided Explanation"
    override val modeWhiteboard = "Professor Smartboard"
    override val modeExplain3D = "3D Explanation"
    override val modeSummary = "Smart Summary"
    override val modeSimplified = "Simplified"
    override val modeDetailed = "Detailed Academic"
    override val modeQa = "Q&A Bank"
    override val modeQuiz = "Quizzes"
    override val modeFlashcards = "Flashcards"
    override val modeComparison = "Comparison"
    override val modeExamReview = "Exam Review"
    override val whiteboardFocusHint = "Explain full subject (leave blank) or focus on a specific topic"
    override val whiteboardStartLecture = "Start Board Lecture"
    override val whiteboardPlayVoice = "Play Professor Voice"
    override val whiteboardPauseVoice = "Pause Lecture"
    override val whiteboardReplayBoard = "Replay Board"
    override val whiteboardBoardStep: (Int, Int) -> String = { cur, tot -> "Board $cur of $tot" }
    override val whiteboardProfessorLecturing = "Professor is writing & lecturing..."
    override val whiteboardProfessorWaiting = "Professor is ready for your response"
    override val whiteboardShowAllText = "Show Full Board"
    override val whiteboardLiveAdditionsTitle = "Live Professor Board Notes"
    override val whiteboardCheckpointTitle = "Professor's Checkpoint Question"
    override val whiteboardShowHint = "Professor Hint"
    override val whiteboardAnswerTab = "Answer Professor"
    override val whiteboardAskTab = "Ask About Board"
    override val whiteboardAnswerInputHint = "Type your answer or tap the mic to speak..."
    override val whiteboardAskInputHint = "Ask the professor about anything on this board..."
    override val whiteboardMicListening = "Professor is listening... speak clearly"
    override val whiteboardMicPermissionDenied = "Microphone permission denied — you can type your response directly."
    override val whiteboardProfessorThinking = "Professor is reviewing your answer & writing on the board..."
    override val whiteboardVerdictCorrect = "Excellent Answer"
    override val whiteboardVerdictPartial = "Almost There — Clarification"
    override val whiteboardVerdictCorrection = "Let's Correct This Together"
    override val whiteboardVerdictAnswered = "Professor's Explanation"
    override val whiteboardContinueNextBoard = "Continue to Next Board"
    override val whiteboardFollowUpLabel = "Professor Follow-Up Question:"
    override val whiteboardLectureTakeaway = "Professor's Final Takeaway"
    override val whiteboardDiagramTitle = "Live Chalkboard Flow Sketch"
    override val generateNow = "Explain with Gemini AI"
    override val regenerate = "Regenerate with Gemini"
    override val savedOfflineBadge = "Saved Offline"
    override val generatingWithAi = "Gemini AI is reading your PDF files directly..."
    override val geminiEngineBadge = "Powered by Google Gemini AI"
    override val comparisonFocusHint = "Comparison focus (optional, e.g., Mitosis vs Meiosis)"
    override val explain3DFocusHint = "3D topic focus (optional, e.g., Action Potential or Synapse)"
    override val explain3DDragHint = "Drag to orbit 360° • Tap any 3D part to inspect"
    override val explain3DStepLabel: (Int, Int) -> String = { cur, tot -> "Step $cur of $tot" }
    override val explain3DComponentsLabel = "3D Model Components"
    override val explain3DAutoRotate = "Auto Orbit"
    override val explain3DResetView = "Reset View"
    override val explain3DPrevStep = "Previous"
    override val explain3DNextStep = "Next"
    override val generateQuiz = "Generate Interactive Quiz"
    override val quizQuestionCount = "Questions"
    override val submitQuiz = "Grade Quiz"
    override val quizScoreTitle: (Int, Int, Int) -> String = { score, total, pct -> "Score: $score / $total ($pct%)" }
    override val quizCorrect = "Correct"
    override val quizIncorrect = "Incorrect"
    override val quizShortAnswerHint = "Type your short answer here..."
    override val quizModelAnswer = "Model Answer & Explanation:"
    override val quizHistory = "Past Quiz Results"
    override val retakeQuiz = "New Quiz"
    override val generateFlashcards = "Generate Flashcards"
    override val tapToFlip = "Tap to flip card"
    override val markMastered = "Mastered"
    override val needsReview = "Review Again"
    override val masteredCount: (Int, Int) -> String = { m, t -> "$m of $t cards mastered" }
    override val cardProgress: (Int, Int) -> String = { idx, total -> "Card $idx of $total" }
    override val tutorWelcome = "I am your dedicated AI Tutor for this subject. Ask any question and I will ground my answer in your PDFs with exact file and page citations."
    override val tutorInputHint = "Ask about any concept, file, or page..."
    override val send = "Send"
    override val clearSnippet = "Clear snippet"
    override val selectedSnippetLabel = "Selected PDF excerpt:"
    override val quickPromptSimplify = "Explain simply"
    override val quickPromptExample = "Give a real-life example"
    override val quickPromptCompare = "Compare key concepts"
    override val quickPromptKeyPoints = "Exam high-yield points"
    override val citationsLabel = "Sources (tap to jump to page):"
    override val toggleTheme = "Toggle theme"
    override val toggleLanguage = "عربي / EN"
    override val retry = "Retry"
    override val aiEngineTitle = "AI Engine & Providers"
    override val aiUsageSummaryTitle = "Live Consumption Analytics"
    override val aiSwitchModelTitle = "Choose AI Provider & Model"
    override val aiTotalTokensLabel = "Total Tokens"
    override val aiTotalRequestsLabel = "Requests"
    override val aiInputTokensLabel = "Input Tokens"
    override val aiOutputTokensLabel = "Output Tokens"
    override val aiLastRequestLabel = "Last Completed Call"
    override val aiNoUsageYet = "No AI requests recorded yet."
    override val aiFreeTierBadge = "Free Tier"
    override val aiBlazeTierBadge = "API Key"
    override val aiActiveBadge = "Active"
    override val aiResetUsage = "Reset Counter"
    override val aiUsageFooterNote = "Usage metrics are recorded automatically from Gemini responses."
    override val aiModelUsageLine: (Long, String) -> String = { reqs, toks -> "$reqs reqs • $toks tokens" }
    override val aiCacheHitsLabel = "Cache Hits (0 req)"
    override val aiMetadataUnavailable = "Unavailable (no usageMetadata)"
    override val aiOperationLogsTitle = "Per-Operation AI Telemetry"
    override val aiNoOperationLogsYet = "No AI operations logged yet."
    override val aiCachedBadge = "Cache"
    override val aiReusedBadge = "Reused"
    override val aiRetriedBadge = "Retried"
    override val done = "Done"
    override val navHome = "Home"
    override val navSolver = "AI Solver"
    override val navMaterials = "Materials"
    override val navTools = "Study Tools"
    override val navSettings = "Settings"
    override val uploadMaterials = "Upload Files (PDF, DOCX, PPTX, Images)"
    override val solverTitle = "AI Homework Solver"
    override val solverSubtitle = "Snap a handwritten or printed question, pick an image, or type it for step-by-step reasoning and visual sketches."
    override val solverTakePhoto = "Camera Snap"
    override val solverPickGallery = "Pick Photo"
    override val solverProblemHint = "Type or paste your problem here (Math, Physics, Chemistry, Biology...)"
    override val solverSolveButton = "Solve Step by Step"
    override val solverSolving = "Analyzing problem & building step-by-step solution..."
    override val solverRecognizedLabel = "Recognized Problem"
    override val solverFormulaLabel = "Core Concept & Formula"
    override val solverStepsLabel = "Step-by-Step Solution"
    override val solverFinalAnswerLabel = "Final Answer"
    override val solverAltMethodLabel = "Alternative Method / Verification"
    override val solverFollowUpHint = "Ask a follow-up question about any step..."
    override val solverHistoryTitle = "Recent Solved Problems"
    override val solverNoHistory = "No solved problems yet. Snap a photo or type your first question!"
    override val solverCameraDenied = "Camera permission denied — you can still pick a photo from gallery or type the problem."
    override val solverClearPhoto = "Remove Photo"
    override val solverNewProblem = "New Problem"
    override val toolsTitle = "Study Tools & Exam Lab"
    override val toolsTabExam = "Timed Exam"
    override val toolsTabFlashcards = "SM-2 Deck"
    override val toolsTabAnalytics = "Weak Topics"
    override val examSelectSubject = "Select Subject for Exam"
    override val examStartTimed = "Start Timed Exam"
    override val examDifficultyLabel = "Difficulty"
    override val examTimerLabel = "Exam Timer"
    override val examUntimed = "Untimed"
    override val examMinutesLabel: (Int) -> String = { m -> "${m}m" }
    override val examFeedbackLabel = "Feedback"
    override val examFeedbackImmediate = "Immediate"
    override val examFeedbackEnd = "End of Exam"
    override val examTimeRemaining = "Time Left"
    override val examTimeUp = "Time's up — Exam submitted automatically"
    override val examWeakTopicsFound = "Weak Topics Detected (< 70%)"
    override val examPracticeWeakTopics = "Practice Weak Topics"
    override val examGenerateRevisionPlan = "Generate AI Revision Plan"
    override val examRevisionPlanTitle = "Personalized AI Revision Plan"
    override val examMatchInstruction = "Pick the matching answer for each item:"
    override val examFillBlankHint = "Type the missing term..."
    override val sm2DueToday: (Int) -> String = { n -> "$n cards due today" }
    override val sm2AllCaughtUp = "All caught up! Every due card has been reviewed."
    override val sm2Again = "Again"
    override val sm2Hard = "Hard"
    override val sm2Good = "Good"
    override val sm2Easy = "Easy"
    override val sm2NextReviewDays: (Int) -> String = { d -> if (d <= 0) "Today" else if (d == 1) "Tomorrow" else "In $d days" }
    override val analyticsNoData = "Complete your first timed exam to unlock per-topic strength & weakness analytics."
    override val analyticsWeakBadge = "Needs Focus"
    override val analyticsMasteredBadge = "Mastered"
    override val analyticsWeakPulseTitle = "Topics Needing Quick Review"
    override val tutorStyleLabel = "Teaching Style"
    override val settingsTitle = "Settings & Profile"
    override val settingsAccountSection = "Account & Cloud Sync (Optional)"
    override val settingsAiSection = "Gemini AI Engine & API Key"
    override val settingsAppearanceSection = "Appearance & Language"
    override val settingsGuestStatus = "Local-First Guest Mode (Full offline & AI access)"
    override val settingsSignedInStatus: (String) -> String = { email -> "Signed in with Google: $email" }
    override val settingsManageAccount = "Manage Google Account"
    override val settingsManageGemini = "Configure Gemini Model & API Key"
    override val homeQuickSnapSolve = "Snap & Solve"
    override val homeQuickSmartboard = "Smartboard"
    override val homeQuickExamLab = "Timed Exam"
    override val homeContinueLearning = "Continue Studying"
}

private class LocalizedStrings(
    override val navHome: String,
    override val navSolver: String,
    override val navMaterials: String,
    override val navTools: String,
    override val navSettings: String,
    override val addSubject: String,
    override val save: String,
    override val cancel: String,
    override val delete: String,
    override val rename: String,
    override val done: String,
    override val retry: String,
    override val aiTutor: String,
    override val knowledgeBase: String,
    override val modeExplain: String,
    override val modeSummary: String,
    override val modeQuiz: String,
    override val modeFlashcards: String,
    override val send: String,
    override val toolsTabExam: String,
    override val examStartTimed: String,
    override val examDifficultyLabel: String,
    override val examTimerLabel: String,
    override val examSelectSubject: String,
    override val submitQuiz: String,
    override val settingsAppearanceSection: String,
    override val toggleLanguage: String,
    override val signOut: String,
    override val questionLanguage: String,
    override val followSystem: String,
    override val quizQuestionCount: String,
    override val sm2Easy: String,
    override val mediumLevel: String,
    override val sm2Hard: String,
    override val mixedLevel: String,
    override val quizCorrect: String,
    override val quizIncorrect: String,
    override val examUntimed: String,
    override val examFeedbackLabel: String,
    override val examFeedbackImmediate: String,
    override val examFeedbackEnd: String,
    override val examTimeUp: String,
    override val toolsTabAnalytics: String,
    override val quizHistory: String,
    override val multipleChoice: String
) : StudyStrings by EnglishStrings {
    override val examMinutesLabel: (Int) -> String = { "$it min" }
    override val examWeakTopicsFound = toolsTabAnalytics
    override val examPracticeWeakTopics = toolsTabAnalytics
    override val dashboard = navHome
    override val subjects = navMaterials
    override val createSubjectTitle = addSubject
    override val toolsTitle = navTools
    override val toolsTabFlashcards = modeFlashcards
    override val settingsTitle = navSettings
    override val homeQuickExamLab = toolsTabExam
    override val solverTitle = navSolver
}

private val translatedUi by lazy {
    mapOf(
        AppLanguage.ZH_HANS to LocalizedStrings(
            navHome = "首页",
            navSolver = "智能解题",
            navMaterials = "资料",
            navTools = "学习工具",
            navSettings = "设置",
            addSubject = "新建科目",
            save = "保存",
            cancel = "取消",
            delete = "删除",
            rename = "重命名",
            done = "完成",
            retry = "重试",
            aiTutor = "智能导师",
            knowledgeBase = "主题",
            modeExplain = "讲解",
            modeSummary = "摘要",
            modeQuiz = "测验",
            modeFlashcards = "闪卡",
            send = "发送",
            toolsTabExam = "限时考试",
            examStartTimed = "开始考试",
            examDifficultyLabel = "难度",
            examTimerLabel = "计时器",
            examSelectSubject = "选择科目",
            submitQuiz = "提交",
            settingsAppearanceSection = "外观和语言",
            toggleLanguage = "语言",
            signOut = "退出登录",
            questionLanguage = "试题语言",
            followSystem = "跟随系统语言",
            quizQuestionCount = "题数",
            sm2Easy = "简单",
            mediumLevel = "中等",
            sm2Hard = "困难",
            mixedLevel = "混合",
            quizCorrect = "正确",
            quizIncorrect = "错误",
            examUntimed = "不限时",
            examFeedbackLabel = "反馈",
            examFeedbackImmediate = "立即",
            examFeedbackEnd = "结束时",
            examTimeUp = "时间到",
            toolsTabAnalytics = "薄弱主题",
            quizHistory = "考试记录",
            multipleChoice = "选择题"
        ),
        AppLanguage.ZH_HANT to LocalizedStrings(
            navHome = "首頁",
            navSolver = "智慧解題",
            navMaterials = "教材",
            navTools = "學習工具",
            navSettings = "設定",
            addSubject = "新增科目",
            save = "儲存",
            cancel = "取消",
            delete = "刪除",
            rename = "重新命名",
            done = "完成",
            retry = "重試",
            aiTutor = "智慧家教",
            knowledgeBase = "主題",
            modeExplain = "講解",
            modeSummary = "摘要",
            modeQuiz = "測驗",
            modeFlashcards = "字卡",
            send = "傳送",
            toolsTabExam = "限時考試",
            examStartTimed = "開始考試",
            examDifficultyLabel = "難度",
            examTimerLabel = "計時器",
            examSelectSubject = "選擇科目",
            submitQuiz = "交卷",
            settingsAppearanceSection = "外觀與語言",
            toggleLanguage = "語言",
            signOut = "登出",
            questionLanguage = "試題語言",
            followSystem = "跟隨系統語言",
            quizQuestionCount = "題數",
            sm2Easy = "簡單",
            mediumLevel = "中等",
            sm2Hard = "困難",
            mixedLevel = "混合",
            quizCorrect = "正確",
            quizIncorrect = "錯誤",
            examUntimed = "不限時",
            examFeedbackLabel = "回饋",
            examFeedbackImmediate = "立即",
            examFeedbackEnd = "結束時",
            examTimeUp = "時間到",
            toolsTabAnalytics = "弱項",
            quizHistory = "考試紀錄",
            multipleChoice = "選擇題"
        ),
        AppLanguage.TR to LocalizedStrings(
            navHome = "Ana sayfa",
            navSolver = "Çözücü",
            navMaterials = "Materyaller",
            navTools = "Araçlar",
            navSettings = "Ayarlar",
            addSubject = "Yeni ders",
            save = "Kaydet",
            cancel = "İptal",
            delete = "Sil",
            rename = "Yeniden adlandır",
            done = "Bitti",
            retry = "Tekrar dene",
            aiTutor = "Yapay zekâ öğretmeni",
            knowledgeBase = "Konular",
            modeExplain = "Açıkla",
            modeSummary = "Özet",
            modeQuiz = "Testler",
            modeFlashcards = "Bilgi kartları",
            send = "Gönder",
            toolsTabExam = "Süreli sınav",
            examStartTimed = "Sınavı başlat",
            examDifficultyLabel = "Zorluk",
            examTimerLabel = "Zamanlayıcı",
            examSelectSubject = "Ders seç",
            submitQuiz = "Teslim et",
            settingsAppearanceSection = "Görünüm ve dil",
            toggleLanguage = "Dil",
            signOut = "Çıkış yap",
            questionLanguage = "Soru dili",
            followSystem = "Sistem dilini kullan",
            quizQuestionCount = "Soru sayısı",
            sm2Easy = "Kolay",
            mediumLevel = "Orta",
            sm2Hard = "Zor",
            mixedLevel = "Karışık",
            quizCorrect = "Doğru",
            quizIncorrect = "Yanlış",
            examUntimed = "Süresiz",
            examFeedbackLabel = "Geri bildirim",
            examFeedbackImmediate = "Hemen",
            examFeedbackEnd = "Sınav sonunda",
            examTimeUp = "Süre doldu",
            toolsTabAnalytics = "Zayıf konular",
            quizHistory = "Sınav geçmişi",
            multipleChoice = "Çoktan seçmeli"
        ),
        AppLanguage.ES to LocalizedStrings(
            navHome = "Inicio",
            navSolver = "Resolver",
            navMaterials = "Materiales",
            navTools = "Herramientas",
            navSettings = "Ajustes",
            addSubject = "Nueva asignatura",
            save = "Guardar",
            cancel = "Cancelar",
            delete = "Eliminar",
            rename = "Renombrar",
            done = "Listo",
            retry = "Reintentar",
            aiTutor = "Tutor de IA",
            knowledgeBase = "Temas",
            modeExplain = "Explicar",
            modeSummary = "Resumen",
            modeQuiz = "Cuestionarios",
            modeFlashcards = "Fichas",
            send = "Enviar",
            toolsTabExam = "Examen cronometrado",
            examStartTimed = "Iniciar examen",
            examDifficultyLabel = "Dificultad",
            examTimerLabel = "Temporizador",
            examSelectSubject = "Elegir asignatura",
            submitQuiz = "Entregar",
            settingsAppearanceSection = "Apariencia e idioma",
            toggleLanguage = "Idioma",
            signOut = "Cerrar sesión",
            questionLanguage = "Idioma de las preguntas",
            followSystem = "Usar idioma del sistema",
            quizQuestionCount = "Preguntas",
            sm2Easy = "Fácil",
            mediumLevel = "Medio",
            sm2Hard = "Difícil",
            mixedLevel = "Mixto",
            quizCorrect = "Correcto",
            quizIncorrect = "Incorrecto",
            examUntimed = "Sin límite",
            examFeedbackLabel = "Comentarios",
            examFeedbackImmediate = "Inmediatos",
            examFeedbackEnd = "Al final",
            examTimeUp = "Tiempo agotado",
            toolsTabAnalytics = "Temas por repasar",
            quizHistory = "Historial de exámenes",
            multipleChoice = "Opción múltiple"
        ),
        AppLanguage.PT_BR to LocalizedStrings(
            navHome = "Início",
            navSolver = "Resolver",
            navMaterials = "Materiais",
            navTools = "Ferramentas",
            navSettings = "Configurações",
            addSubject = "Nova matéria",
            save = "Salvar",
            cancel = "Cancelar",
            delete = "Excluir",
            rename = "Renomear",
            done = "Concluir",
            retry = "Tentar novamente",
            aiTutor = "Tutor de IA",
            knowledgeBase = "Tópicos",
            modeExplain = "Explicar",
            modeSummary = "Resumo",
            modeQuiz = "Testes",
            modeFlashcards = "Cartões",
            send = "Enviar",
            toolsTabExam = "Prova cronometrada",
            examStartTimed = "Iniciar prova",
            examDifficultyLabel = "Dificuldade",
            examTimerLabel = "Cronômetro",
            examSelectSubject = "Escolher matéria",
            submitQuiz = "Entregar",
            settingsAppearanceSection = "Aparência e idioma",
            toggleLanguage = "Idioma",
            signOut = "Sair",
            questionLanguage = "Idioma das questões",
            followSystem = "Usar idioma do sistema",
            quizQuestionCount = "Questões",
            sm2Easy = "Fácil",
            mediumLevel = "Médio",
            sm2Hard = "Difícil",
            mixedLevel = "Misto",
            quizCorrect = "Correto",
            quizIncorrect = "Incorreto",
            examUntimed = "Sem limite",
            examFeedbackLabel = "Feedback",
            examFeedbackImmediate = "Imediato",
            examFeedbackEnd = "No final",
            examTimeUp = "Tempo esgotado",
            toolsTabAnalytics = "Pontos fracos",
            quizHistory = "Histórico de provas",
            multipleChoice = "Múltipla escolha"
        ),
        AppLanguage.IT to LocalizedStrings(
            navHome = "Home",
            navSolver = "Risolutore",
            navMaterials = "Materiali",
            navTools = "Strumenti",
            navSettings = "Impostazioni",
            addSubject = "Nuova materia",
            save = "Salva",
            cancel = "Annulla",
            delete = "Elimina",
            rename = "Rinomina",
            done = "Fine",
            retry = "Riprova",
            aiTutor = "Tutor IA",
            knowledgeBase = "Argomenti",
            modeExplain = "Spiega",
            modeSummary = "Riassunto",
            modeQuiz = "Quiz",
            modeFlashcards = "Schede",
            send = "Invia",
            toolsTabExam = "Esame a tempo",
            examStartTimed = "Inizia esame",
            examDifficultyLabel = "Difficoltà",
            examTimerLabel = "Timer",
            examSelectSubject = "Scegli materia",
            submitQuiz = "Consegna",
            settingsAppearanceSection = "Aspetto e lingua",
            toggleLanguage = "Lingua",
            signOut = "Esci",
            questionLanguage = "Lingua delle domande",
            followSystem = "Usa lingua di sistema",
            quizQuestionCount = "Domande",
            sm2Easy = "Facile",
            mediumLevel = "Medio",
            sm2Hard = "Difficile",
            mixedLevel = "Misto",
            quizCorrect = "Corretto",
            quizIncorrect = "Errato",
            examUntimed = "Senza limite",
            examFeedbackLabel = "Riscontro",
            examFeedbackImmediate = "Immediato",
            examFeedbackEnd = "Alla fine",
            examTimeUp = "Tempo scaduto",
            toolsTabAnalytics = "Punti deboli",
            quizHistory = "Cronologia esami",
            multipleChoice = "Scelta multipla"
        ),
        AppLanguage.JA to LocalizedStrings(
            navHome = "ホーム",
            navSolver = "問題解決",
            navMaterials = "教材",
            navTools = "学習ツール",
            navSettings = "設定",
            addSubject = "科目を追加",
            save = "保存",
            cancel = "キャンセル",
            delete = "削除",
            rename = "名前を変更",
            done = "完了",
            retry = "再試行",
            aiTutor = "AI講師",
            knowledgeBase = "トピック",
            modeExplain = "解説",
            modeSummary = "要約",
            modeQuiz = "クイズ",
            modeFlashcards = "暗記カード",
            send = "送信",
            toolsTabExam = "時間制限付き試験",
            examStartTimed = "試験開始",
            examDifficultyLabel = "難易度",
            examTimerLabel = "タイマー",
            examSelectSubject = "科目を選択",
            submitQuiz = "提出",
            settingsAppearanceSection = "外観と言語",
            toggleLanguage = "言語",
            signOut = "ログアウト",
            questionLanguage = "出題言語",
            followSystem = "システム言語を使用",
            quizQuestionCount = "問題数",
            sm2Easy = "簡単",
            mediumLevel = "普通",
            sm2Hard = "難しい",
            mixedLevel = "混合",
            quizCorrect = "正解",
            quizIncorrect = "不正解",
            examUntimed = "時間制限なし",
            examFeedbackLabel = "フィードバック",
            examFeedbackImmediate = "すぐに",
            examFeedbackEnd = "終了時",
            examTimeUp = "時間切れ",
            toolsTabAnalytics = "苦手分野",
            quizHistory = "試験履歴",
            multipleChoice = "選択式"
        ),
        AppLanguage.KO to LocalizedStrings(
            navHome = "홈",
            navSolver = "문제 풀이",
            navMaterials = "학습 자료",
            navTools = "학습 도구",
            navSettings = "설정",
            addSubject = "새 과목",
            save = "저장",
            cancel = "취소",
            delete = "삭제",
            rename = "이름 변경",
            done = "완료",
            retry = "다시 시도",
            aiTutor = "AI 튜터",
            knowledgeBase = "주제",
            modeExplain = "설명",
            modeSummary = "요약",
            modeQuiz = "퀴즈",
            modeFlashcards = "암기 카드",
            send = "보내기",
            toolsTabExam = "시간 제한 시험",
            examStartTimed = "시험 시작",
            examDifficultyLabel = "난이도",
            examTimerLabel = "타이머",
            examSelectSubject = "과목 선택",
            submitQuiz = "제출",
            settingsAppearanceSection = "화면 및 언어",
            toggleLanguage = "언어",
            signOut = "로그아웃",
            questionLanguage = "문제 언어",
            followSystem = "시스템 언어 사용",
            quizQuestionCount = "문항 수",
            sm2Easy = "쉬움",
            mediumLevel = "보통",
            sm2Hard = "어려움",
            mixedLevel = "혼합",
            quizCorrect = "정답",
            quizIncorrect = "오답",
            examUntimed = "시간 제한 없음",
            examFeedbackLabel = "피드백",
            examFeedbackImmediate = "즉시",
            examFeedbackEnd = "종료 후",
            examTimeUp = "시간 종료",
            toolsTabAnalytics = "취약 주제",
            quizHistory = "시험 기록",
            multipleChoice = "객관식"
        ),
        AppLanguage.DE to LocalizedStrings(
            navHome = "Start",
            navSolver = "Löser",
            navMaterials = "Materialien",
            navTools = "Lernwerkzeuge",
            navSettings = "Einstellungen",
            addSubject = "Neues Fach",
            save = "Speichern",
            cancel = "Abbrechen",
            delete = "Löschen",
            rename = "Umbenennen",
            done = "Fertig",
            retry = "Erneut versuchen",
            aiTutor = "KI-Tutor",
            knowledgeBase = "Themen",
            modeExplain = "Erklären",
            modeSummary = "Zusammenfassung",
            modeQuiz = "Tests",
            modeFlashcards = "Karteikarten",
            send = "Senden",
            toolsTabExam = "Zeitprüfung",
            examStartTimed = "Prüfung starten",
            examDifficultyLabel = "Schwierigkeit",
            examTimerLabel = "Timer",
            examSelectSubject = "Fach wählen",
            submitQuiz = "Abgeben",
            settingsAppearanceSection = "Darstellung und Sprache",
            toggleLanguage = "Sprache",
            signOut = "Abmelden",
            questionLanguage = "Fragensprache",
            followSystem = "Systemsprache verwenden",
            quizQuestionCount = "Fragenanzahl",
            sm2Easy = "Leicht",
            mediumLevel = "Mittel",
            sm2Hard = "Schwer",
            mixedLevel = "Gemischt",
            quizCorrect = "Richtig",
            quizIncorrect = "Falsch",
            examUntimed = "Ohne Zeitlimit",
            examFeedbackLabel = "Rückmeldung",
            examFeedbackImmediate = "Sofort",
            examFeedbackEnd = "Am Ende",
            examTimeUp = "Zeit abgelaufen",
            toolsTabAnalytics = "Schwächen",
            quizHistory = "Prüfungsverlauf",
            multipleChoice = "Auswahlfragen"
        ),
        AppLanguage.TH to LocalizedStrings(
            navHome = "หน้าหลัก",
            navSolver = "แก้โจทย์",
            navMaterials = "สื่อการเรียน",
            navTools = "เครื่องมือ",
            navSettings = "การตั้งค่า",
            addSubject = "เพิ่มวิชา",
            save = "บันทึก",
            cancel = "ยกเลิก",
            delete = "ลบ",
            rename = "เปลี่ยนชื่อ",
            done = "เสร็จสิ้น",
            retry = "ลองอีกครั้ง",
            aiTutor = "ติวเตอร์ AI",
            knowledgeBase = "หัวข้อ",
            modeExplain = "อธิบาย",
            modeSummary = "สรุป",
            modeQuiz = "แบบทดสอบ",
            modeFlashcards = "บัตรคำ",
            send = "ส่ง",
            toolsTabExam = "ข้อสอบจับเวลา",
            examStartTimed = "เริ่มสอบ",
            examDifficultyLabel = "ความยาก",
            examTimerLabel = "ตัวจับเวลา",
            examSelectSubject = "เลือกวิชา",
            submitQuiz = "ส่งคำตอบ",
            settingsAppearanceSection = "รูปลักษณ์และภาษา",
            toggleLanguage = "ภาษา",
            signOut = "ออกจากระบบ",
            questionLanguage = "ภาษาของคำถาม",
            followSystem = "ใช้ภาษาของระบบ",
            quizQuestionCount = "จำนวนข้อ",
            sm2Easy = "ง่าย",
            mediumLevel = "ปานกลาง",
            sm2Hard = "ยาก",
            mixedLevel = "ผสม",
            quizCorrect = "ถูก",
            quizIncorrect = "ผิด",
            examUntimed = "ไม่จำกัดเวลา",
            examFeedbackLabel = "ผลตอบกลับ",
            examFeedbackImmediate = "ทันที",
            examFeedbackEnd = "เมื่อจบ",
            examTimeUp = "หมดเวลา",
            toolsTabAnalytics = "หัวข้อที่ต้องทบทวน",
            quizHistory = "ประวัติการสอบ",
            multipleChoice = "ปรนัย"
        ),
        AppLanguage.FR to LocalizedStrings(
            navHome = "Accueil",
            navSolver = "Résoudre",
            navMaterials = "Supports",
            navTools = "Outils",
            navSettings = "Paramètres",
            addSubject = "Nouvelle matière",
            save = "Enregistrer",
            cancel = "Annuler",
            delete = "Supprimer",
            rename = "Renommer",
            done = "Terminé",
            retry = "Réessayer",
            aiTutor = "Tuteur IA",
            knowledgeBase = "Thèmes",
            modeExplain = "Expliquer",
            modeSummary = "Résumé",
            modeQuiz = "Quiz",
            modeFlashcards = "Fiches",
            send = "Envoyer",
            toolsTabExam = "Examen chronométré",
            examStartTimed = "Commencer l’examen",
            examDifficultyLabel = "Difficulté",
            examTimerLabel = "Minuteur",
            examSelectSubject = "Choisir une matière",
            submitQuiz = "Rendre la copie",
            settingsAppearanceSection = "Apparence et langue",
            toggleLanguage = "Langue",
            signOut = "Déconnexion",
            questionLanguage = "Langue des questions",
            followSystem = "Utiliser la langue du système",
            quizQuestionCount = "Questions",
            sm2Easy = "Facile",
            mediumLevel = "Moyen",
            sm2Hard = "Difficile",
            mixedLevel = "Mixte",
            quizCorrect = "Correct",
            quizIncorrect = "Incorrect",
            examUntimed = "Sans limite",
            examFeedbackLabel = "Correction",
            examFeedbackImmediate = "Immédiate",
            examFeedbackEnd = "À la fin",
            examTimeUp = "Temps écoulé",
            toolsTabAnalytics = "Points faibles",
            quizHistory = "Historique des examens",
            multipleChoice = "Choix multiple"
        ),
        AppLanguage.VI to LocalizedStrings(
            navHome = "Trang chủ",
            navSolver = "Giải bài",
            navMaterials = "Tài liệu",
            navTools = "Công cụ",
            navSettings = "Cài đặt",
            addSubject = "Thêm môn học",
            save = "Lưu",
            cancel = "Hủy",
            delete = "Xóa",
            rename = "Đổi tên",
            done = "Xong",
            retry = "Thử lại",
            aiTutor = "Gia sư AI",
            knowledgeBase = "Chủ đề",
            modeExplain = "Giải thích",
            modeSummary = "Tóm tắt",
            modeQuiz = "Trắc nghiệm",
            modeFlashcards = "Thẻ ghi nhớ",
            send = "Gửi",
            toolsTabExam = "Thi có giới hạn giờ",
            examStartTimed = "Bắt đầu thi",
            examDifficultyLabel = "Độ khó",
            examTimerLabel = "Hẹn giờ",
            examSelectSubject = "Chọn môn",
            submitQuiz = "Nộp bài",
            settingsAppearanceSection = "Giao diện và ngôn ngữ",
            toggleLanguage = "Ngôn ngữ",
            signOut = "Đăng xuất",
            questionLanguage = "Ngôn ngữ câu hỏi",
            followSystem = "Dùng ngôn ngữ hệ thống",
            quizQuestionCount = "Số câu hỏi",
            sm2Easy = "Dễ",
            mediumLevel = "Trung bình",
            sm2Hard = "Khó",
            mixedLevel = "Hỗn hợp",
            quizCorrect = "Đúng",
            quizIncorrect = "Sai",
            examUntimed = "Không giới hạn",
            examFeedbackLabel = "Phản hồi",
            examFeedbackImmediate = "Ngay lập tức",
            examFeedbackEnd = "Cuối bài",
            examTimeUp = "Hết giờ",
            toolsTabAnalytics = "Chủ đề yếu",
            quizHistory = "Lịch sử thi",
            multipleChoice = "Trắc nghiệm"
        ),
        AppLanguage.PL to LocalizedStrings(
            navHome = "Start",
            navSolver = "Rozwiąż",
            navMaterials = "Materiały",
            navTools = "Narzędzia",
            navSettings = "Ustawienia",
            addSubject = "Nowy przedmiot",
            save = "Zapisz",
            cancel = "Anuluj",
            delete = "Usuń",
            rename = "Zmień nazwę",
            done = "Gotowe",
            retry = "Spróbuj ponownie",
            aiTutor = "Korepetytor AI",
            knowledgeBase = "Tematy",
            modeExplain = "Wyjaśnij",
            modeSummary = "Podsumowanie",
            modeQuiz = "Testy",
            modeFlashcards = "Fiszki",
            send = "Wyślij",
            toolsTabExam = "Egzamin na czas",
            examStartTimed = "Rozpocznij egzamin",
            examDifficultyLabel = "Trudność",
            examTimerLabel = "Minutnik",
            examSelectSubject = "Wybierz przedmiot",
            submitQuiz = "Oddaj pracę",
            settingsAppearanceSection = "Wygląd i język",
            toggleLanguage = "Język",
            signOut = "Wyloguj się",
            questionLanguage = "Język pytań",
            followSystem = "Użyj języka systemowego",
            quizQuestionCount = "Liczba pytań",
            sm2Easy = "Łatwy",
            mediumLevel = "Średni",
            sm2Hard = "Trudny",
            mixedLevel = "Mieszany",
            quizCorrect = "Poprawnie",
            quizIncorrect = "Błędnie",
            examUntimed = "Bez limitu",
            examFeedbackLabel = "Informacja zwrotna",
            examFeedbackImmediate = "Od razu",
            examFeedbackEnd = "Na końcu",
            examTimeUp = "Koniec czasu",
            toolsTabAnalytics = "Słabe strony",
            quizHistory = "Historia egzaminów",
            multipleChoice = "Wielokrotny wybór"
        ),
        AppLanguage.ID to LocalizedStrings(
            navHome = "Beranda",
            navSolver = "Pemecah soal",
            navMaterials = "Materi",
            navTools = "Alat belajar",
            navSettings = "Pengaturan",
            addSubject = "Mata pelajaran baru",
            save = "Simpan",
            cancel = "Batal",
            delete = "Hapus",
            rename = "Ganti nama",
            done = "Selesai",
            retry = "Coba lagi",
            aiTutor = "Tutor AI",
            knowledgeBase = "Topik",
            modeExplain = "Jelaskan",
            modeSummary = "Ringkasan",
            modeQuiz = "Kuis",
            modeFlashcards = "Kartu belajar",
            send = "Kirim",
            toolsTabExam = "Ujian berwaktu",
            examStartTimed = "Mulai ujian",
            examDifficultyLabel = "Kesulitan",
            examTimerLabel = "Pewaktu",
            examSelectSubject = "Pilih mata pelajaran",
            submitQuiz = "Kumpulkan",
            settingsAppearanceSection = "Tampilan dan bahasa",
            toggleLanguage = "Bahasa",
            signOut = "Keluar",
            questionLanguage = "Bahasa soal",
            followSystem = "Ikuti bahasa sistem",
            quizQuestionCount = "Jumlah soal",
            sm2Easy = "Mudah",
            mediumLevel = "Sedang",
            sm2Hard = "Sulit",
            mixedLevel = "Campuran",
            quizCorrect = "Benar",
            quizIncorrect = "Salah",
            examUntimed = "Tanpa batas",
            examFeedbackLabel = "Umpan balik",
            examFeedbackImmediate = "Langsung",
            examFeedbackEnd = "Di akhir",
            examTimeUp = "Waktu habis",
            toolsTabAnalytics = "Topik lemah",
            quizHistory = "Riwayat ujian",
            multipleChoice = "Pilihan ganda"
        ),
        AppLanguage.RU to LocalizedStrings(
            navHome = "Главная",
            navSolver = "Решение задач",
            navMaterials = "Материалы",
            navTools = "Инструменты",
            navSettings = "Настройки",
            addSubject = "Новый предмет",
            save = "Сохранить",
            cancel = "Отмена",
            delete = "Удалить",
            rename = "Переименовать",
            done = "Готово",
            retry = "Повторить",
            aiTutor = "ИИ-репетитор",
            knowledgeBase = "Темы",
            modeExplain = "Объяснить",
            modeSummary = "Конспект",
            modeQuiz = "Тесты",
            modeFlashcards = "Карточки",
            send = "Отправить",
            toolsTabExam = "Экзамен на время",
            examStartTimed = "Начать экзамен",
            examDifficultyLabel = "Сложность",
            examTimerLabel = "Таймер",
            examSelectSubject = "Выбрать предмет",
            submitQuiz = "Сдать",
            settingsAppearanceSection = "Вид и язык",
            toggleLanguage = "Язык",
            signOut = "Выйти",
            questionLanguage = "Язык вопросов",
            followSystem = "Язык системы",
            quizQuestionCount = "Число вопросов",
            sm2Easy = "Легко",
            mediumLevel = "Средне",
            sm2Hard = "Сложно",
            mixedLevel = "Смешанный",
            quizCorrect = "Верно",
            quizIncorrect = "Неверно",
            examUntimed = "Без ограничения",
            examFeedbackLabel = "Обратная связь",
            examFeedbackImmediate = "Сразу",
            examFeedbackEnd = "В конце",
            examTimeUp = "Время вышло",
            toolsTabAnalytics = "Слабые темы",
            quizHistory = "История экзаменов",
            multipleChoice = "Выбор ответа"
        ),
        AppLanguage.HI to LocalizedStrings(
            navHome = "होम",
            navSolver = "हल करें",
            navMaterials = "सामग्री",
            navTools = "अध्ययन उपकरण",
            navSettings = "सेटिंग्स",
            addSubject = "नया विषय",
            save = "सहेजें",
            cancel = "रद्द करें",
            delete = "हटाएँ",
            rename = "नाम बदलें",
            done = "हो गया",
            retry = "फिर प्रयास करें",
            aiTutor = "एआई शिक्षक",
            knowledgeBase = "विषयवस्तु",
            modeExplain = "समझाएँ",
            modeSummary = "सारांश",
            modeQuiz = "प्रश्नोत्तरी",
            modeFlashcards = "फ़्लैशकार्ड",
            send = "भेजें",
            toolsTabExam = "समयबद्ध परीक्षा",
            examStartTimed = "परीक्षा शुरू करें",
            examDifficultyLabel = "कठिनाई",
            examTimerLabel = "टाइमर",
            examSelectSubject = "विषय चुनें",
            submitQuiz = "जमा करें",
            settingsAppearanceSection = "रूप और भाषा",
            toggleLanguage = "भाषा",
            signOut = "साइन आउट करें",
            questionLanguage = "प्रश्नों की भाषा",
            followSystem = "सिस्टम की भाषा अपनाएँ",
            quizQuestionCount = "प्रश्नों की संख्या",
            sm2Easy = "आसान",
            mediumLevel = "मध्यम",
            sm2Hard = "कठिन",
            mixedLevel = "मिश्रित",
            quizCorrect = "सही",
            quizIncorrect = "गलत",
            examUntimed = "समय सीमा नहीं",
            examFeedbackLabel = "प्रतिक्रिया",
            examFeedbackImmediate = "तुरंत",
            examFeedbackEnd = "अंत में",
            examTimeUp = "समय समाप्त",
            toolsTabAnalytics = "कमज़ोर विषय",
            quizHistory = "परीक्षा इतिहास",
            multipleChoice = "बहुविकल्पीय"
        ),
        AppLanguage.MS to LocalizedStrings(
            navHome = "Utama",
            navSolver = "Penyelesai",
            navMaterials = "Bahan",
            navTools = "Alat belajar",
            navSettings = "Tetapan",
            addSubject = "Subjek baharu",
            save = "Simpan",
            cancel = "Batal",
            delete = "Padam",
            rename = "Namakan semula",
            done = "Selesai",
            retry = "Cuba lagi",
            aiTutor = "Tutor AI",
            knowledgeBase = "Topik",
            modeExplain = "Terangkan",
            modeSummary = "Ringkasan",
            modeQuiz = "Kuiz",
            modeFlashcards = "Kad imbas",
            send = "Hantar",
            toolsTabExam = "Peperiksaan bermasa",
            examStartTimed = "Mula peperiksaan",
            examDifficultyLabel = "Kesukaran",
            examTimerLabel = "Pemasa",
            examSelectSubject = "Pilih subjek",
            submitQuiz = "Serahkan",
            settingsAppearanceSection = "Paparan dan bahasa",
            toggleLanguage = "Bahasa",
            signOut = "Log keluar",
            questionLanguage = "Bahasa soalan",
            followSystem = "Ikut bahasa sistem",
            quizQuestionCount = "Bilangan soalan",
            sm2Easy = "Mudah",
            mediumLevel = "Sederhana",
            sm2Hard = "Sukar",
            mixedLevel = "Campuran",
            quizCorrect = "Betul",
            quizIncorrect = "Salah",
            examUntimed = "Tanpa had",
            examFeedbackLabel = "Maklum balas",
            examFeedbackImmediate = "Serta-merta",
            examFeedbackEnd = "Pada akhir",
            examTimeUp = "Masa tamat",
            toolsTabAnalytics = "Topik lemah",
            quizHistory = "Sejarah peperiksaan",
            multipleChoice = "Aneka pilihan"
        ),
        AppLanguage.CS to LocalizedStrings(
            navHome = "Domů",
            navSolver = "Řešení",
            navMaterials = "Materiály",
            navTools = "Nástroje",
            navSettings = "Nastavení",
            addSubject = "Nový předmět",
            save = "Uložit",
            cancel = "Zrušit",
            delete = "Smazat",
            rename = "Přejmenovat",
            done = "Hotovo",
            retry = "Zkusit znovu",
            aiTutor = "AI lektor",
            knowledgeBase = "Témata",
            modeExplain = "Vysvětlit",
            modeSummary = "Shrnutí",
            modeQuiz = "Kvízy",
            modeFlashcards = "Kartičky",
            send = "Odeslat",
            toolsTabExam = "Zkouška na čas",
            examStartTimed = "Zahájit zkoušku",
            examDifficultyLabel = "Obtížnost",
            examTimerLabel = "Časovač",
            examSelectSubject = "Vybrat předmět",
            submitQuiz = "Odevzdat",
            settingsAppearanceSection = "Vzhled a jazyk",
            toggleLanguage = "Jazyk",
            signOut = "Odhlásit se",
            questionLanguage = "Jazyk otázek",
            followSystem = "Použít jazyk systému",
            quizQuestionCount = "Počet otázek",
            sm2Easy = "Snadné",
            mediumLevel = "Střední",
            sm2Hard = "Těžké",
            mixedLevel = "Smíšené",
            quizCorrect = "Správně",
            quizIncorrect = "Špatně",
            examUntimed = "Bez limitu",
            examFeedbackLabel = "Zpětná vazba",
            examFeedbackImmediate = "Ihned",
            examFeedbackEnd = "Na konci",
            examTimeUp = "Čas vypršel",
            toolsTabAnalytics = "Slabá místa",
            quizHistory = "Historie zkoušek",
            multipleChoice = "Výběr z možností"
        ),
        AppLanguage.NL to LocalizedStrings(
            navHome = "Start",
            navSolver = "Oplosser",
            navMaterials = "Lesmateriaal",
            navTools = "Hulpmiddelen",
            navSettings = "Instellingen",
            addSubject = "Nieuw vak",
            save = "Opslaan",
            cancel = "Annuleren",
            delete = "Verwijderen",
            rename = "Naam wijzigen",
            done = "Klaar",
            retry = "Opnieuw proberen",
            aiTutor = "AI-docent",
            knowledgeBase = "Onderwerpen",
            modeExplain = "Uitleg",
            modeSummary = "Samenvatting",
            modeQuiz = "Quizzen",
            modeFlashcards = "Flitskaarten",
            send = "Verzenden",
            toolsTabExam = "Toets op tijd",
            examStartTimed = "Toets starten",
            examDifficultyLabel = "Moeilijkheid",
            examTimerLabel = "Timer",
            examSelectSubject = "Vak kiezen",
            submitQuiz = "Inleveren",
            settingsAppearanceSection = "Weergave en taal",
            toggleLanguage = "Taal",
            signOut = "Afmelden",
            questionLanguage = "Taal van de vragen",
            followSystem = "Systeemtaal gebruiken",
            quizQuestionCount = "Aantal vragen",
            sm2Easy = "Makkelijk",
            mediumLevel = "Gemiddeld",
            sm2Hard = "Moeilijk",
            mixedLevel = "Gemengd",
            quizCorrect = "Juist",
            quizIncorrect = "Onjuist",
            examUntimed = "Geen tijdslimiet",
            examFeedbackLabel = "Feedback",
            examFeedbackImmediate = "Direct",
            examFeedbackEnd = "Aan het einde",
            examTimeUp = "Tijd om",
            toolsTabAnalytics = "Zwakke punten",
            quizHistory = "Toetsgeschiedenis",
            multipleChoice = "Meerkeuze"
        ),
        AppLanguage.UK to LocalizedStrings(
            navHome = "Головна",
            navSolver = "Розв’язання",
            navMaterials = "Матеріали",
            navTools = "Інструменти",
            navSettings = "Налаштування",
            addSubject = "Новий предмет",
            save = "Зберегти",
            cancel = "Скасувати",
            delete = "Видалити",
            rename = "Перейменувати",
            done = "Готово",
            retry = "Повторити",
            aiTutor = "ШІ-репетитор",
            knowledgeBase = "Теми",
            modeExplain = "Пояснити",
            modeSummary = "Підсумок",
            modeQuiz = "Тести",
            modeFlashcards = "Картки",
            send = "Надіслати",
            toolsTabExam = "Іспит на час",
            examStartTimed = "Почати іспит",
            examDifficultyLabel = "Складність",
            examTimerLabel = "Таймер",
            examSelectSubject = "Вибрати предмет",
            submitQuiz = "Здати",
            settingsAppearanceSection = "Вигляд і мова",
            toggleLanguage = "Мова",
            signOut = "Вийти",
            questionLanguage = "Мова запитань",
            followSystem = "Мова системи",
            quizQuestionCount = "Кількість запитань",
            sm2Easy = "Легко",
            mediumLevel = "Середньо",
            sm2Hard = "Складно",
            mixedLevel = "Змішаний",
            quizCorrect = "Правильно",
            quizIncorrect = "Неправильно",
            examUntimed = "Без обмежень",
            examFeedbackLabel = "Відгук",
            examFeedbackImmediate = "Одразу",
            examFeedbackEnd = "Наприкінці",
            examTimeUp = "Час вичерпано",
            toolsTabAnalytics = "Слабкі теми",
            quizHistory = "Історія іспитів",
            multipleChoice = "Вибір відповіді"
        ),
        AppLanguage.EL to LocalizedStrings(
            navHome = "Αρχική",
            navSolver = "Επίλυση",
            navMaterials = "Υλικό",
            navTools = "Εργαλεία",
            navSettings = "Ρυθμίσεις",
            addSubject = "Νέο μάθημα",
            save = "Αποθήκευση",
            cancel = "Ακύρωση",
            delete = "Διαγραφή",
            rename = "Μετονομασία",
            done = "Τέλος",
            retry = "Επανάληψη",
            aiTutor = "Καθηγητής AI",
            knowledgeBase = "Θέματα",
            modeExplain = "Εξήγηση",
            modeSummary = "Σύνοψη",
            modeQuiz = "Κουίζ",
            modeFlashcards = "Κάρτες",
            send = "Αποστολή",
            toolsTabExam = "Εξέταση με χρόνο",
            examStartTimed = "Έναρξη εξέτασης",
            examDifficultyLabel = "Δυσκολία",
            examTimerLabel = "Χρονόμετρο",
            examSelectSubject = "Επιλογή μαθήματος",
            submitQuiz = "Υποβολή",
            settingsAppearanceSection = "Εμφάνιση και γλώσσα",
            toggleLanguage = "Γλώσσα",
            signOut = "Αποσύνδεση",
            questionLanguage = "Γλώσσα ερωτήσεων",
            followSystem = "Γλώσσα συστήματος",
            quizQuestionCount = "Αριθμός ερωτήσεων",
            sm2Easy = "Εύκολο",
            mediumLevel = "Μέτριο",
            sm2Hard = "Δύσκολο",
            mixedLevel = "Μικτό",
            quizCorrect = "Σωστό",
            quizIncorrect = "Λάθος",
            examUntimed = "Χωρίς όριο",
            examFeedbackLabel = "Ανατροφοδότηση",
            examFeedbackImmediate = "Άμεσα",
            examFeedbackEnd = "Στο τέλος",
            examTimeUp = "Τέλος χρόνου",
            toolsTabAnalytics = "Αδυναμίες",
            quizHistory = "Ιστορικό εξετάσεων",
            multipleChoice = "Πολλαπλή επιλογή"
        ),
        AppLanguage.DA to LocalizedStrings(
            navHome = "Hjem",
            navSolver = "Opgaveløser",
            navMaterials = "Materialer",
            navTools = "Værktøjer",
            navSettings = "Indstillinger",
            addSubject = "Nyt fag",
            save = "Gem",
            cancel = "Annuller",
            delete = "Slet",
            rename = "Omdøb",
            done = "Færdig",
            retry = "Prøv igen",
            aiTutor = "AI-tutor",
            knowledgeBase = "Emner",
            modeExplain = "Forklar",
            modeSummary = "Resumé",
            modeQuiz = "Quizzer",
            modeFlashcards = "Huskekort",
            send = "Send",
            toolsTabExam = "Prøve på tid",
            examStartTimed = "Start prøve",
            examDifficultyLabel = "Sværhedsgrad",
            examTimerLabel = "Timer",
            examSelectSubject = "Vælg fag",
            submitQuiz = "Aflever",
            settingsAppearanceSection = "Udseende og sprog",
            toggleLanguage = "Sprog",
            signOut = "Log ud",
            questionLanguage = "Spørgsmålssprog",
            followSystem = "Brug systemsprog",
            quizQuestionCount = "Antal spørgsmål",
            sm2Easy = "Let",
            mediumLevel = "Middel",
            sm2Hard = "Svær",
            mixedLevel = "Blandet",
            quizCorrect = "Korrekt",
            quizIncorrect = "Forkert",
            examUntimed = "Uden tidsgrænse",
            examFeedbackLabel = "Feedback",
            examFeedbackImmediate = "Straks",
            examFeedbackEnd = "Til sidst",
            examTimeUp = "Tiden er gået",
            toolsTabAnalytics = "Svage emner",
            quizHistory = "Prøvehistorik",
            multipleChoice = "Flere svarmuligheder"
        ),
        AppLanguage.HU to LocalizedStrings(
            navHome = "Kezdőlap",
            navSolver = "Megoldó",
            navMaterials = "Tananyagok",
            navTools = "Eszközök",
            navSettings = "Beállítások",
            addSubject = "Új tantárgy",
            save = "Mentés",
            cancel = "Mégse",
            delete = "Törlés",
            rename = "Átnevezés",
            done = "Kész",
            retry = "Újra",
            aiTutor = "AI-oktató",
            knowledgeBase = "Témák",
            modeExplain = "Magyarázat",
            modeSummary = "Összefoglaló",
            modeQuiz = "Kvízek",
            modeFlashcards = "Tanulókártyák",
            send = "Küldés",
            toolsTabExam = "Időzített vizsga",
            examStartTimed = "Vizsga indítása",
            examDifficultyLabel = "Nehézség",
            examTimerLabel = "Időzítő",
            examSelectSubject = "Tantárgy kiválasztása",
            submitQuiz = "Beadás",
            settingsAppearanceSection = "Megjelenés és nyelv",
            toggleLanguage = "Nyelv",
            signOut = "Kijelentkezés",
            questionLanguage = "Kérdések nyelve",
            followSystem = "Rendszernyelv használata",
            quizQuestionCount = "Kérdések száma",
            sm2Easy = "Könnyű",
            mediumLevel = "Közepes",
            sm2Hard = "Nehéz",
            mixedLevel = "Vegyes",
            quizCorrect = "Helyes",
            quizIncorrect = "Helytelen",
            examUntimed = "Időkorlát nélkül",
            examFeedbackLabel = "Visszajelzés",
            examFeedbackImmediate = "Azonnal",
            examFeedbackEnd = "A végén",
            examTimeUp = "Lejárt az idő",
            toolsTabAnalytics = "Gyenge pontok",
            quizHistory = "Vizsgaelőzmények",
            multipleChoice = "Feleletválasztás"
        ),
        AppLanguage.NB to LocalizedStrings(
            navHome = "Hjem",
            navSolver = "Oppgaveløser",
            navMaterials = "Materiell",
            navTools = "Verktøy",
            navSettings = "Innstillinger",
            addSubject = "Nytt fag",
            save = "Lagre",
            cancel = "Avbryt",
            delete = "Slett",
            rename = "Gi nytt navn",
            done = "Ferdig",
            retry = "Prøv igjen",
            aiTutor = "KI-lærer",
            knowledgeBase = "Emner",
            modeExplain = "Forklar",
            modeSummary = "Sammendrag",
            modeQuiz = "Oppgaver",
            modeFlashcards = "Huskekort",
            send = "Send",
            toolsTabExam = "Tidsprøve",
            examStartTimed = "Start prøven",
            examDifficultyLabel = "Vanskelighetsgrad",
            examTimerLabel = "Tidtaker",
            examSelectSubject = "Velg fag",
            submitQuiz = "Lever",
            settingsAppearanceSection = "Utseende og språk",
            toggleLanguage = "Språk",
            signOut = "Logg ut",
            questionLanguage = "Spørsmålsspråk",
            followSystem = "Bruk systemspråk",
            quizQuestionCount = "Antall spørsmål",
            sm2Easy = "Lett",
            mediumLevel = "Middels",
            sm2Hard = "Vanskelig",
            mixedLevel = "Blandet",
            quizCorrect = "Riktig",
            quizIncorrect = "Feil",
            examUntimed = "Uten tidsgrense",
            examFeedbackLabel = "Tilbakemelding",
            examFeedbackImmediate = "Straks",
            examFeedbackEnd = "Til slutt",
            examTimeUp = "Tiden er ute",
            toolsTabAnalytics = "Svake emner",
            quizHistory = "Prøvehistorikk",
            multipleChoice = "Flervalg"
        ),
        AppLanguage.SV to LocalizedStrings(
            navHome = "Hem",
            navSolver = "Problemlösare",
            navMaterials = "Material",
            navTools = "Verktyg",
            navSettings = "Inställningar",
            addSubject = "Nytt ämne",
            save = "Spara",
            cancel = "Avbryt",
            delete = "Ta bort",
            rename = "Byt namn",
            done = "Klar",
            retry = "Försök igen",
            aiTutor = "AI-lärare",
            knowledgeBase = "Områden",
            modeExplain = "Förklara",
            modeSummary = "Sammanfattning",
            modeQuiz = "Frågesport",
            modeFlashcards = "Minneskort",
            send = "Skicka",
            toolsTabExam = "Tidsbegränsat prov",
            examStartTimed = "Starta prov",
            examDifficultyLabel = "Svårighetsgrad",
            examTimerLabel = "Timer",
            examSelectSubject = "Välj ämne",
            submitQuiz = "Lämna in",
            settingsAppearanceSection = "Utseende och språk",
            toggleLanguage = "Språk",
            signOut = "Logga ut",
            questionLanguage = "Frågespråk",
            followSystem = "Använd systemspråk",
            quizQuestionCount = "Antal frågor",
            sm2Easy = "Lätt",
            mediumLevel = "Medel",
            sm2Hard = "Svår",
            mixedLevel = "Blandad",
            quizCorrect = "Rätt",
            quizIncorrect = "Fel",
            examUntimed = "Utan tidsgräns",
            examFeedbackLabel = "Återkoppling",
            examFeedbackImmediate = "Direkt",
            examFeedbackEnd = "I slutet",
            examTimeUp = "Tiden är ute",
            toolsTabAnalytics = "Svaga områden",
            quizHistory = "Provhistorik",
            multipleChoice = "Flerval"
        ),
        AppLanguage.FI to LocalizedStrings(
            navHome = "Etusivu",
            navSolver = "Ratkaisin",
            navMaterials = "Materiaalit",
            navTools = "Työkalut",
            navSettings = "Asetukset",
            addSubject = "Uusi aine",
            save = "Tallenna",
            cancel = "Peruuta",
            delete = "Poista",
            rename = "Nimeä uudelleen",
            done = "Valmis",
            retry = "Yritä uudelleen",
            aiTutor = "Tekoälyopettaja",
            knowledgeBase = "Aiheet",
            modeExplain = "Selitä",
            modeSummary = "Yhteenveto",
            modeQuiz = "Visat",
            modeFlashcards = "Muistikortit",
            send = "Lähetä",
            toolsTabExam = "Ajastettu koe",
            examStartTimed = "Aloita koe",
            examDifficultyLabel = "Vaikeustaso",
            examTimerLabel = "Ajastin",
            examSelectSubject = "Valitse aine",
            submitQuiz = "Palauta",
            settingsAppearanceSection = "Ulkoasu ja kieli",
            toggleLanguage = "Kieli",
            signOut = "Kirjaudu ulos",
            questionLanguage = "Kysymysten kieli",
            followSystem = "Käytä järjestelmän kieltä",
            quizQuestionCount = "Kysymysten määrä",
            sm2Easy = "Helppo",
            mediumLevel = "Keskitaso",
            sm2Hard = "Vaikea",
            mixedLevel = "Sekoitus",
            quizCorrect = "Oikein",
            quizIncorrect = "Väärin",
            examUntimed = "Ei aikarajaa",
            examFeedbackLabel = "Palaute",
            examFeedbackImmediate = "Heti",
            examFeedbackEnd = "Lopussa",
            examTimeUp = "Aika loppui",
            toolsTabAnalytics = "Heikot aiheet",
            quizHistory = "Koehistoria",
            multipleChoice = "Monivalinta"
        ),
        AppLanguage.RO to LocalizedStrings(
            navHome = "Acasă",
            navSolver = "Rezolvări",
            navMaterials = "Materiale",
            navTools = "Instrumente",
            navSettings = "Setări",
            addSubject = "Materie nouă",
            save = "Salvează",
            cancel = "Anulează",
            delete = "Șterge",
            rename = "Redenumește",
            done = "Gata",
            retry = "Încearcă din nou",
            aiTutor = "Tutor IA",
            knowledgeBase = "Subiecte",
            modeExplain = "Explică",
            modeSummary = "Rezumat",
            modeQuiz = "Teste",
            modeFlashcards = "Fișe",
            send = "Trimite",
            toolsTabExam = "Examen cronometrat",
            examStartTimed = "Începe examenul",
            examDifficultyLabel = "Dificultate",
            examTimerLabel = "Cronometru",
            examSelectSubject = "Alege materia",
            submitQuiz = "Predă",
            settingsAppearanceSection = "Aspect și limbă",
            toggleLanguage = "Limbă",
            signOut = "Deconectare",
            questionLanguage = "Limba întrebărilor",
            followSystem = "Folosește limba sistemului",
            quizQuestionCount = "Număr de întrebări",
            sm2Easy = "Ușor",
            mediumLevel = "Mediu",
            sm2Hard = "Greu",
            mixedLevel = "Mixt",
            quizCorrect = "Corect",
            quizIncorrect = "Incorect",
            examUntimed = "Fără limită",
            examFeedbackLabel = "Feedback",
            examFeedbackImmediate = "Imediat",
            examFeedbackEnd = "La final",
            examTimeUp = "Timp expirat",
            toolsTabAnalytics = "Puncte slabe",
            quizHistory = "Istoric examene",
            multipleChoice = "Alegere multiplă"
        ),
        AppLanguage.FIL to LocalizedStrings(
            navHome = "Home",
            navSolver = "Tagalutas",
            navMaterials = "Mga materyal",
            navTools = "Mga gamit",
            navSettings = "Mga setting",
            addSubject = "Bagong asignatura",
            save = "I-save",
            cancel = "Kanselahin",
            delete = "Burahin",
            rename = "Palitan ang pangalan",
            done = "Tapos",
            retry = "Subukang muli",
            aiTutor = "AI na guro",
            knowledgeBase = "Mga paksa",
            modeExplain = "Ipaliwanag",
            modeSummary = "Buod",
            modeQuiz = "Mga pagsusulit",
            modeFlashcards = "Mga flashcard",
            send = "Ipadala",
            toolsTabExam = "Pagsusulit na may oras",
            examStartTimed = "Simulan ang pagsusulit",
            examDifficultyLabel = "Hirap",
            examTimerLabel = "Orasan",
            examSelectSubject = "Pumili ng asignatura",
            submitQuiz = "Ipasa",
            settingsAppearanceSection = "Anyo at wika",
            toggleLanguage = "Wika",
            signOut = "Mag-sign out",
            questionLanguage = "Wika ng mga tanong",
            followSystem = "Gamitin ang wika ng system",
            quizQuestionCount = "Bilang ng tanong",
            sm2Easy = "Madali",
            mediumLevel = "Katamtaman",
            sm2Hard = "Mahirap",
            mixedLevel = "Halo-halo",
            quizCorrect = "Tama",
            quizIncorrect = "Mali",
            examUntimed = "Walang takdang oras",
            examFeedbackLabel = "Puna",
            examFeedbackImmediate = "Agad",
            examFeedbackEnd = "Sa dulo",
            examTimeUp = "Tapos na ang oras",
            toolsTabAnalytics = "Mahihinang paksa",
            quizHistory = "Kasaysayan ng pagsusulit",
            multipleChoice = "Maraming pagpipilian"
        )
    )
}

private val completeUi by lazy {
    translatedUi.mapValues { (locale, base) -> lazy { CompleteStudyStrings(locale, base) } }
}

private class CompleteStudyStrings(locale: AppLanguage, base: StudyStrings) : StudyStrings by base {
    override val appTitle = "Knowra"
    override val appSubtitle = uiLabel("Smart Study Platform", locale)
    override val signInTitle = uiLabel("Welcome to Knowra", locale)
    override val signInSubtitle = "${uiLabel("Transform your PDF lectures into an interactive study workspace with cited AI tutoring, summaries, quizzes, and flashcards synced permanently", locale)}."
    override val signInWithGoogle = uiLabel("Sign in with Google", locale)
    override val offlineBanner = "${uiLabel("Offline mode — browse your PDFs and saved study guides; AI generation requires an internet connection", locale)}."
    override val onlineRequiredForAi = "${uiLabel("An internet connection is required for AI features", locale)}."
    override val recentActivity = uiLabel("Recent Activity", locale)
    override val recentlyStudied = uiLabel("Recently Studied", locale)
    override val overallProgress = uiLabel("Overall Mastery", locale)
    override val addPdfsToSubject = uiLabel("Add PDFs to Subject", locale)
    override val uploadPdfs = uiLabel("Upload PDFs", locale)
    override val searchSubjects = "${uiLabel("Search subjects", locale)}..."
    override val noSubjectsTitle = uiLabel("Build Your Smart Library", locale)
    override val noSubjectsHint = "${uiLabel("Create your first subject and upload PDF lectures to unlock structured explanations, quizzes, flashcards, and a cited AI tutor", locale)}."
    override val noActivityYet = "${uiLabel("No study activity yet. Upload a PDF or start a study session", locale)}."
    override val filesCount: (Int) -> String = { n -> "$n ${uiLabel("files", locale)}" }
    override val pagesCount: (Int) -> String = { n -> "$n ${uiLabel("pages", locale)}" }
    override val progressLabel: (Int) -> String = { p -> "$p% ${uiLabel("complete", locale)}" }
    override val lastReadLabel: (String, Int) -> String = { file, page -> "${uiLabel("Last read", locale)}: $file • ${uiLabel("Page", locale)} $page" }
    override val editSubjectTitle = uiLabel("Edit Subject", locale)
    override val subjectNameLabel = "${uiLabel("Subject name (e.g., Medical Physics", locale)})"
    override val subjectDescLabel = "${uiLabel("Short description or semester (optional", locale)})"
    override val chooseColor = uiLabel("Accent Color", locale)
    override val chooseIcon = uiLabel("Subject Icon", locale)
    override val replaceFile = uiLabel("Replace File", locale)
    override val moveUp = uiLabel("Move Up", locale)
    override val moveDown = uiLabel("Move Down", locale)
    override val confirmDeleteSubject = "${uiLabel("Delete this subject along with its local PDF files and saved study guides", locale)}?"
    override val selectTargetSubject = uiLabel("Select a subject to add PDF files", locale)
    override val pdfViewer = uiLabel("PDF Viewer", locale)
    override val studyStudio = uiLabel("Study Modes", locale)
    override val filesAndChapters = uiLabel("Files & Chapters", locale)
    override val allFilesUnified = "${uiLabel("All Files (Unified Source", locale)})"
    override val singleFileScope = uiLabel("Current File Only", locale)
    override val showSplitView = uiLabel("Split Screen", locale)
    override val hidePdfPane = uiLabel("Hide PDF", locale)
    override val processingPdfs = "${uiLabel("Processing PDF files", locale)}..."
    override val noPdfsYet = uiLabel("No PDFs uploaded for this subject yet", locale)
    override val noPdfsHint = "${uiLabel("Upload one or multiple PDFs at once to build your topics", locale)}."
    override val pageIndicator: (Int, Int) -> String = { curr, total -> "${uiLabel("Page", locale)} $curr ${uiLabel("of", locale)} $total" }
    override val diagramDetectedBadge = uiLabel("Diagram / Figure", locale)
    override val ocrAppliedBadge = uiLabel("Vision OCR Applied", locale)
    override val runVisionOcr = uiLabel("Run Vision OCR on Page", locale)
    override val extractedTextDrawer = uiLabel("Extracted Text & Snippet Selection", locale)
    override val askTutorAboutPage = uiLabel("Explain This Page", locale)
    override val askTutorAboutSelection = uiLabel("Ask Tutor About Selection", locale)
    override val pasteOrSelectSnippetHint = "${uiLabel("Select or refine text from this page to ask the tutor", locale)}..."
    override val explainSelection = uiLabel("Explain Selected Text", locale)
    override val corruptedPdfError = "${uiLabel("The PDF file appears corrupted or invalid", locale)}."
    override val passwordProtectedPdfError = "${uiLabel("This PDF is password-protected and cannot be opened", locale)}."
    override val ingestStageCopying = "${uiLabel("Copying PDF locally", locale)}..."
    override val ingestStageValidating = "${uiLabel("Validating PDF structure", locale)}..."
    override val ingestStageExtracting = "${uiLabel("Extracting text, headings & diagrams", locale)}..."
    override val ingestStageOcr = "${uiLabel("Running Vision OCR on scanned pages", locale)}..."
    override val ingestStageChunking = "${uiLabel("Chunking & indexing for RAG retrieval", locale)}..."
    override val ingestStageComplete = uiLabel("Processing complete", locale)
    override val buildKnowledgeBase = uiLabel("Extract Topics", locale)
    override val rebuildKnowledgeBase = uiLabel("Refresh Topics", locale)
    override val knowledgeBaseEmptyHint = "${uiLabel("Tap 'Extract Topics' to extract units, definitions, cross-file links, conflicts, and scientific glossary", locale)}."
    override val unitsAndChapters = uiLabel("Organized Units & Chapters", locale)
    override val keyConcepts = uiLabel("Key Concepts & Definitions", locale)
    override val crossFileRelations = uiLabel("Cross-File Connections", locale)
    override val duplicatesAndConflicts = uiLabel("Repeated & Conflicting Info", locale)
    override val scientificGlossary = uiLabel("Scientific Terminology", locale)
    override val jumpToPage: (String, Int) -> String = { file, page -> "$file • ${uiLabel("Page", locale)} $page" }
    override val modeWhiteboard = uiLabel("Professor Smartboard", locale)
    override val modeExplain3D = uiLabel("3D Explanation", locale)
    override val modeSimplified = uiLabel("Simplified", locale)
    override val modeDetailed = uiLabel("Detailed Academic", locale)
    override val modeQa = uiLabel("Q&A Bank", locale)
    override val modeComparison = uiLabel("Comparison", locale)
    override val modeExamReview = uiLabel("Exam Review", locale)
    override val whiteboardFocusHint = uiLabel("Explain full subject (leave blank) or focus on a specific topic", locale)
    override val whiteboardStartLecture = uiLabel("Start Board Lecture", locale)
    override val whiteboardPlayVoice = uiLabel("Play Professor Voice", locale)
    override val whiteboardPauseVoice = uiLabel("Pause Lecture", locale)
    override val whiteboardReplayBoard = uiLabel("Replay Board", locale)
    override val whiteboardBoardStep: (Int, Int) -> String = { cur, tot -> "${uiLabel("Board", locale)} $cur ${uiLabel("of", locale)} $tot" }
    override val whiteboardProfessorLecturing = "${uiLabel("Professor is writing & lecturing", locale)}..."
    override val whiteboardProfessorWaiting = uiLabel("Professor is ready for your response", locale)
    override val whiteboardShowAllText = uiLabel("Show Full Board", locale)
    override val whiteboardLiveAdditionsTitle = uiLabel("Live Professor Board Notes", locale)
    override val whiteboardCheckpointTitle = uiLabel("Professor's Checkpoint Question", locale)
    override val whiteboardShowHint = uiLabel("Professor Hint", locale)
    override val whiteboardAnswerTab = uiLabel("Answer Professor", locale)
    override val whiteboardAskTab = uiLabel("Ask About Board", locale)
    override val whiteboardAnswerInputHint = "${uiLabel("Type your answer or tap the mic to speak", locale)}..."
    override val whiteboardAskInputHint = "${uiLabel("Ask the professor about anything on this board", locale)}..."
    override val whiteboardMicListening = uiLabel("Professor is listening... speak clearly", locale)
    override val whiteboardMicPermissionDenied = "${uiLabel("Microphone permission denied — you can type your response directly", locale)}."
    override val whiteboardProfessorThinking = "${uiLabel("Professor is reviewing your answer & writing on the board", locale)}..."
    override val whiteboardVerdictCorrect = uiLabel("Excellent Answer", locale)
    override val whiteboardVerdictPartial = uiLabel("Almost There — Clarification", locale)
    override val whiteboardVerdictCorrection = uiLabel("Let's Correct This Together", locale)
    override val whiteboardVerdictAnswered = uiLabel("Professor's Explanation", locale)
    override val whiteboardContinueNextBoard = uiLabel("Continue to Next Board", locale)
    override val whiteboardFollowUpLabel = "${uiLabel("Professor Follow-Up Question", locale)}:"
    override val whiteboardLectureTakeaway = uiLabel("Professor's Final Takeaway", locale)
    override val whiteboardDiagramTitle = uiLabel("Live Chalkboard Flow Sketch", locale)
    override val generateNow = uiLabel("Explain with Gemini AI", locale)
    override val regenerate = uiLabel("Regenerate with Gemini", locale)
    override val savedOfflineBadge = uiLabel("Saved Offline", locale)
    override val generatingWithAi = "${uiLabel("Gemini AI is reading your PDF files directly", locale)}..."
    override val geminiEngineBadge = uiLabel("Powered by Google Gemini AI", locale)
    override val comparisonFocusHint = "${uiLabel("Comparison focus (optional, e.g., Mitosis vs Meiosis", locale)})"
    override val explain3DFocusHint = "${uiLabel("3D topic focus (optional, e.g., Action Potential or Synapse", locale)})"
    override val explain3DDragHint = uiLabel("Drag to orbit 360° • Tap any 3D part to inspect", locale)
    override val explain3DStepLabel: (Int, Int) -> String = { cur, tot -> "${uiLabel("Step", locale)} $cur ${uiLabel("of", locale)} $tot" }
    override val explain3DComponentsLabel = uiLabel("3D Model Components", locale)
    override val explain3DAutoRotate = uiLabel("Auto Orbit", locale)
    override val explain3DResetView = uiLabel("Reset View", locale)
    override val explain3DPrevStep = uiLabel("Previous", locale)
    override val explain3DNextStep = uiLabel("Next", locale)
    override val generateQuiz = uiLabel("Generate Interactive Quiz", locale)
    override val quizScoreTitle: (Int, Int, Int) -> String = { score, total, pct -> "${uiLabel("Score", locale)}: $score / $total ($pct%)" }
    override val quizShortAnswerHint = "${uiLabel("Type your short answer here", locale)}..."
    override val quizModelAnswer = "${uiLabel("Model Answer & Explanation", locale)}:"
    override val retakeQuiz = uiLabel("New Quiz", locale)
    override val generateFlashcards = uiLabel("Generate Flashcards", locale)
    override val tapToFlip = uiLabel("Tap to flip card", locale)
    override val markMastered = uiLabel("Mastered", locale)
    override val needsReview = uiLabel("Review Again", locale)
    override val masteredCount: (Int, Int) -> String = { m, t -> "$m ${uiLabel("of", locale)} $t ${uiLabel("cards mastered", locale)}" }
    override val cardProgress: (Int, Int) -> String = { idx, total -> "${uiLabel("Card", locale)} $idx ${uiLabel("of", locale)} $total" }
    override val tutorWelcome = "${uiLabel("I am your dedicated AI Tutor for this subject. Ask any question and I will ground my answer in your PDFs with exact file and page citations", locale)}."
    override val tutorInputHint = "${uiLabel("Ask about any concept, file, or page", locale)}..."
    override val clearSnippet = uiLabel("Clear snippet", locale)
    override val selectedSnippetLabel = "${uiLabel("Selected PDF excerpt", locale)}:"
    override val quickPromptSimplify = uiLabel("Explain simply", locale)
    override val quickPromptExample = uiLabel("Give a real-life example", locale)
    override val quickPromptCompare = uiLabel("Compare key concepts", locale)
    override val quickPromptKeyPoints = uiLabel("Exam high-yield points", locale)
    override val citationsLabel = "${uiLabel("Sources (tap to jump to page", locale)}):"
    override val toggleTheme = uiLabel("Toggle theme", locale)
    override val aiEngineTitle = uiLabel("AI Engine & Providers", locale)
    override val aiUsageSummaryTitle = uiLabel("Live Consumption Analytics", locale)
    override val aiSwitchModelTitle = uiLabel("Choose AI Provider & Model", locale)
    override val aiTotalTokensLabel = uiLabel("Total Tokens", locale)
    override val aiTotalRequestsLabel = uiLabel("Requests", locale)
    override val aiInputTokensLabel = uiLabel("Input Tokens", locale)
    override val aiOutputTokensLabel = uiLabel("Output Tokens", locale)
    override val aiLastRequestLabel = uiLabel("Last Completed Call", locale)
    override val aiNoUsageYet = "${uiLabel("No AI requests recorded yet", locale)}."
    override val aiFreeTierBadge = uiLabel("Free Tier", locale)
    override val aiBlazeTierBadge = uiLabel("API Key", locale)
    override val aiActiveBadge = uiLabel("Active", locale)
    override val aiResetUsage = uiLabel("Reset Counter", locale)
    override val aiUsageFooterNote = "${uiLabel("Usage metrics are recorded automatically from Gemini responses", locale)}."
    override val aiModelUsageLine: (Long, String) -> String = { reqs, toks -> "$reqs ${uiLabel("reqs", locale)} • $toks ${uiLabel("tokens", locale)}" }
    override val aiCacheHitsLabel = "${uiLabel("Cache Hits (0 req", locale)})"
    override val aiMetadataUnavailable = "${uiLabel("Unavailable (no usageMetadata", locale)})"
    override val aiOperationLogsTitle = uiLabel("Per-Operation AI Telemetry", locale)
    override val aiNoOperationLogsYet = "${uiLabel("No AI operations logged yet", locale)}."
    override val aiCachedBadge = uiLabel("Cache", locale)
    override val aiReusedBadge = uiLabel("Reused", locale)
    override val aiRetriedBadge = uiLabel("Retried", locale)
    override val uploadMaterials = "${uiLabel("Upload Files (PDF, DOCX, PPTX, Images", locale)})"
    override val solverSubtitle = "${uiLabel("Snap a handwritten or printed question, pick an image, or type it for step-by-step reasoning and visual sketches", locale)}."
    override val solverTakePhoto = uiLabel("Camera Snap", locale)
    override val solverPickGallery = uiLabel("Pick Photo", locale)
    override val solverProblemHint = "${uiLabel("Type or paste your problem here (Math, Physics, Chemistry, Biology", locale)}...)"
    override val solverSolveButton = uiLabel("Solve Step by Step", locale)
    override val solverSolving = "${uiLabel("Analyzing problem & building step-by-step solution", locale)}..."
    override val solverRecognizedLabel = uiLabel("Recognized Problem", locale)
    override val solverFormulaLabel = uiLabel("Core Concept & Formula", locale)
    override val solverStepsLabel = uiLabel("Step-by-Step Solution", locale)
    override val solverFinalAnswerLabel = uiLabel("Final Answer", locale)
    override val solverAltMethodLabel = uiLabel("Alternative Method / Verification", locale)
    override val solverFollowUpHint = "${uiLabel("Ask a follow-up question about any step", locale)}..."
    override val solverHistoryTitle = uiLabel("Recent Solved Problems", locale)
    override val solverNoHistory = "${uiLabel("No solved problems yet. Snap a photo or type your first question", locale)}!"
    override val solverCameraDenied = "${uiLabel("Camera permission denied — you can still pick a photo from gallery or type the problem", locale)}."
    override val solverClearPhoto = uiLabel("Remove Photo", locale)
    override val solverNewProblem = uiLabel("New Problem", locale)
    override val examTimeRemaining = uiLabel("Time Left", locale)
    override val examGenerateRevisionPlan = uiLabel("Generate AI Revision Plan", locale)
    override val examRevisionPlanTitle = uiLabel("Personalized AI Revision Plan", locale)
    override val examMatchInstruction = "${uiLabel("Pick the matching answer for each item", locale)}:"
    override val examFillBlankHint = "${uiLabel("Type the missing term", locale)}..."
    override val sm2DueToday: (Int) -> String = { n -> "$n ${uiLabel("cards due today", locale)}" }
    override val sm2AllCaughtUp = "${uiLabel("All caught up! Every due card has been reviewed", locale)}."
    override val sm2Again = uiLabel("Again", locale)
    override val sm2Good = uiLabel("Good", locale)
    override val sm2NextReviewDays: (Int) -> String = { d -> if (d <= 0) uiLabel("Today", locale) else if (d == 1) uiLabel("Tomorrow", locale) else "${uiLabel("In", locale)} $d ${uiLabel("days", locale)}" }
    override val analyticsNoData = "${uiLabel("Complete your first timed exam to unlock per-topic strength & weakness analytics", locale)}."
    override val analyticsWeakBadge = uiLabel("Needs Focus", locale)
    override val analyticsMasteredBadge = uiLabel("Mastered", locale)
    override val analyticsWeakPulseTitle = uiLabel("Topics Needing Quick Review", locale)
    override val tutorStyleLabel = uiLabel("Teaching Style", locale)
    override val settingsAccountSection = "${uiLabel("Account & Cloud Sync (Optional", locale)})"
    override val settingsAiSection = uiLabel("Gemini AI Engine & API Key", locale)
    override val settingsGuestStatus = "${uiLabel("Local-First Guest Mode (Full offline & AI access", locale)})"
    override val settingsSignedInStatus: (String) -> String = { email -> "${uiLabel("Signed in with Google", locale)}: $email" }
    override val settingsManageAccount = uiLabel("Manage Google Account", locale)
    override val settingsManageGemini = uiLabel("Configure Gemini Model & API Key", locale)
    override val homeQuickSnapSolve = uiLabel("Snap & Solve", locale)
    override val homeQuickSmartboard = uiLabel("Smartboard", locale)
    override val homeContinueLearning = uiLabel("Continue Studying", locale)
}
