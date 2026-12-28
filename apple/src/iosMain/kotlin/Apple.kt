package knowra

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

fun previewController(session: Session, platform: Platform): UIViewController {
    val preview = Preview(session, platform)
    return ComposeUIViewController { StudyApp(session, preview) }
}

fun controller(session: Session, platform: Platform): UIViewController =
    ComposeUIViewController { StudyApp(session, platform) }
