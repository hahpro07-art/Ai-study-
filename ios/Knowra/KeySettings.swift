import SwiftUI

struct KeySettings: View {
    @Environment(\.dismiss) private var dismiss
    @State private var key = ""
    @State private var active = false
    @State private var busy = false
    @State private var notice = ""
    @State private var confirm = false
    var body: some View {
        NavigationStack {
            Form {
                Section {
                    LabeledContent("المصدر", value: active ? "Gemini API" :
                        (GeminiAccess.cloudConfigured ? "Firebase AI Logic" : "غير مُعدّ"))
                    SecureField(active ? "مفتاح بديل" : "مفتاح Gemini API", text: $key)
                        .textInputAutocapitalization(.never).autocorrectionDisabled()
                        .environment(\.layoutDirection, .leftToRight)
                    Button(action: verify) {
                        if busy { ProgressView() } else { Text("تحقّق وحفظ") }
                    }.disabled(busy || key.isEmpty)
                    if !notice.isEmpty { Text(notice).font(.footnote).foregroundStyle(.secondary) }
                } header: { Text("المعلّم الذكي") } footer: {
                    Text(active && KeyVault.temporary ? "المفتاح متاح لهذه الجلسة فقط." : "نحفظ المفتاح في سلسلة مفاتيح الجهاز عند توفرها. تُحسب الطلبات على حصّتك.")
                }
                if active {
                    Button("حذف المفتاح", role: .destructive) { confirm = true }.disabled(busy)
                        .confirmationDialog("حذف المفتاح من هذا الجهاز؟", isPresented: $confirm) {
                            Button("حذف المفتاح", role: .destructive) {
                                do {
                                    try KeyVault.remove()
                                    active = false
                                    key = ""
                                    notice = GeminiAccess.cloudConfigured ? "تم الرجوع إلى Firebase." : "تم حذف المفتاح."
                                } catch { notice = TutorFailure.storage.localizedDescription }
                            }
                        }
                }
            }
            .navigationTitle("مفتاح Gemini API").navigationBarTitleDisplayMode(.inline)
            .toolbar { Button("تم") { dismiss() }.disabled(busy) }
            .interactiveDismissDisabled(busy)
            .onAppear {
                do { active = try KeyVault.read() != nil }
                catch { notice = TutorFailure.storage.localizedDescription }
            }
            .onDisappear { key = "" }
        }
    }

    private func verify() {
        busy = true
        notice = ""
        let input = key
        Task { @MainActor in
            defer { busy = false }
            do {
                let clean = try GeminiAccess.validate(input)
                _ = try await GeminiAccess().verify(clean)
                try KeyVault.save(clean)
                active = true
                key = ""
                notice = KeyVault.temporary ? "تم التفعيل لهذه الجلسة فقط." : "تم تفعيل المفتاح."
            } catch { notice = (error as? TutorFailure ?? .offline).localizedDescription }
        }
    }
}

struct StudySettings: View {
    let back: () -> Void
    let backups: () -> Void
    @AppStorage("appearance") private var appearance = 0
    @AppStorage("studyLanguage") private var language = "Arabic"
    @AppStorage("nightPDF") private var night = false
    @AppStorage("studyMemory") private var memory = ""
    @AppStorage("penWidth") private var width = 2.0
    @AppStorage("steady") private var steady = true
    @State private var keys = false
    var body: some View {
        NavigationStack {
            List {
                Button(action: backups) { Label("النسخ الاحتياطية", systemImage: "externaldrive") }
                NavigationLink {
                    Form {
                        Picker("المظهر", selection: $appearance) {
                            Text("الجهاز").tag(0); Text("فاتح").tag(1); Text("داكن").tag(2)
                        }
                        Picker("لغة الشرح", selection: $language) {
                            Text("العربية").tag("Arabic"); Text("English").tag("English"); Text("اللغتان").tag("Arabic and English")
                        }
                        Toggle("قراءة PDF ليلية", isOn: $night)
                    }.navigationTitle("المظهر واللغات")
                } label: { Label("المظهر واللغات", systemImage: "sun.max") }
                NavigationLink {
                    Form {
                        TextField("كيف تفضّل الشرح؟", text: $memory, axis: .vertical).lineLimit(3...8)
                        ForEach(["شرح خطوة بخطوة", "استخدم أمثلة عملية", "عرّف المصطلحات الإنجليزية"], id: \.self) { phrase in
                            Button(phrase) { memory += (memory.isEmpty ? "" : "\n") + phrase }.disabled(memory.contains(phrase))
                        }
                    }.navigationTitle("ذاكرة الذكاء الاصطناعي")
                } label: { Label("ذاكرة الذكاء الاصطناعي", systemImage: "brain.head.profile") }
                Button { keys = true } label: { Label("مفتاح Gemini API", systemImage: "key") }
                NavigationLink {
                    Form {
                        Text("سمك القلم")
                        Slider(value: $width, in: 0.5...10, step: 0.5)
                        Toggle("تثبيت الخط", isOn: $steady)
                    }.navigationTitle("إعدادات القلم")
                } label: { Label("إعدادات القلم", systemImage: "pencil.tip") }
                LabeledContent("حول KNOWRA", value: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "")
            }.navigationTitle("الإعدادات").navigationBarTitleDisplayMode(.inline)
                .scrollContentBackground(.hidden).background(StudyStyle.canvas)
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button("رجوع", action: back) } }
                .sheet(isPresented: $keys) { KeySettings() }
        }
    }
}
