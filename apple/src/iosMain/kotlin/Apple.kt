package knowra

import androidx.compose.ui.viewinterop.UIKitView
import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIView
import platform.UIKit.UIViewController

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
fun controller(session: Session, platform: Platform, pdfView: UIView): UIViewController =
    ComposeUIViewController {
        StudyApp(session, platform) { modifier -> UIKitView(factory = { pdfView }, modifier = modifier) }
    }
