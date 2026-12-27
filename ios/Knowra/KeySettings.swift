import SwiftUI

struct KeySettings: View {
    @Environment(\.dismiss) private var dismiss
    @AppStorage("studyLanguage") private var language = "Arabic"
    @AppStorage("studyMemory") private var memory = ""
    @AppStorage("nightPDF") private var night = false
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
                    #if KNOWRA_PLAYGROUND
                    Text("يُستخدم المفتاح لهذه الجلسة فقط. تُرسل الأسئلة إلى Google وتُحسب على حصّتك.")
                    #else
                    Text("يُحفظ المفتاح في سلسلة مفاتيح هذا الجهاز فقط. تُرسل الأسئلة إلى Google وتُحسب على حصّتك.")
                    #endif
                }
                Section("الدراسة") {
                    Picker("لغة الشرح", selection: $language) {
                        Text("العربية").tag("Arabic")
                        Text("English").tag("English")
                        Text("اللغتان").tag("Arabic and English")
                    }
                    TextField("ذاكرة المعلّم • كيف تفضّل الشرح؟", text: $memory, axis: .vertical)
                        .lineLimit(2...5)
                    Toggle("قراءة PDF ليلية", isOn: $night)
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
            .navigationTitle("الإعدادات").navigationBarTitleDisplayMode(.inline)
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
                notice = "تم تفعيل المفتاح."
            } catch { notice = (error as? TutorFailure ?? .offline).localizedDescription }
        }
    }
}
