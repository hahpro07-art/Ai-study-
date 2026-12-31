"""Build an Apple source set directly from the production Android source tree.
Only translate platform APIs and select portable declarations. Never write to app/.
"""
from pathlib import Path
import re
import shutil

base = Path(__file__).resolve().parent
android = base.parent / 'app/src/main/java/com/example'
out = base / 'build/androidSource'
if out.exists():
    shutil.rmtree(out)
out.mkdir(parents=True)

def read(path):
    return (android / (path + '.kt')).read_text()

def write(path, text):
    dest = out / (path + '.kt')
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_text(text)

def section(text, start, end):
    i = text.index(start)
    return text[i:text.index(end, i+len(start))]

def cut(text, start, end, replacement=''):
    return text.replace(section(text, start, end), replacement, 1)

def clean(text, exclude):
    return '\n'.join(line for line in text.split('\n') if not line.startswith(tuple('import '+s for s in exclude)))

components = 'ui/components/'
materials = components + 'materials/'
workspace = 'ui/screens/workspace/'
for path in ['core/AppStrings','ui/theme/Color','ui/theme/ScholarDesignTokens',
             components+'PdfSplitWorkspace',components+'SubjectIcons', workspace+'WorkspaceTopBar',
             materials+'MaterialsCreationDialogs', materials+'MaterialsDragDrop', materials+'SidebarFolderTree']:
    write(path, read(path))

write('core/AppLanguage', read('core/AcademicLanguagePreferences').split('/**')[0])
theme = clean(read('ui/theme/Theme'), ['android.', 'androidx.core.', 'androidx.compose.ui.platform.LocalView'])
write('ui/theme/Theme', cut(theme, '    val view = LocalView', '    CompositionLocalProvider('))
typ = read('ui/theme/Type').replace('import com.example.R', 'import androidx.compose.runtime.Composable\nimport knowra.fontFamily')
typ = typ.replace('import androidx.compose.ui.text.font.Font\n','')
typ = re.sub(r'val (\w+FontFamily) = FontFamily\(\s*Font\(R.font.(\w+), FontWeight.Normal\)\s*\)',
             r'val \1: FontFamily @Composable get() = fontFamily("\2")',typ)
write('ui/theme/Type', typ.replace('val Typography = Typography(', 'val Typography: Typography @Composable get() = Typography('))

def uiImports(source):
    return clean('\n'.join(line for line in source.splitlines() if line.startswith(('package ', 'import '))),
        ['android.', 'androidx.annotation.', 'androidx.compose.ui.res.', 'com.example.R','java.',
         'com.example.domain.pdf.Prepared','com.example.domain.pdf.Duplicate']) + '\n\n'

design = read(components+'ScholarDesignComponents')
write(components+'Design',uiImports(design) +
      section(design,'@Composable\nfun ScholarSearchBar','\n/**') +
      section(design,'@Composable\nfun ScholarHairlineDivider','\n/**'))
selector = read(materials+'ImportDestinationAndConflictDialog')
write(materials+'Destination',uiImports(selector) + selector[selector.index('@Composable\nfun SubjectDestinationChipSelector'):].split('private fun')[0])
cards = clean(read(materials+'MaterialsDocumentCards'), ['java.'])
cards = cards.replace('SimpleDateFormat("MMM d", Locale.US).format(Date(millis))','knowra.shortDate(millis)')
write(materials+'MaterialsDocumentCards',cards)
overview = clean(read(materials+'MaterialsOverviewAndSidebar'), ['java.'])
overview = overview.replace('String.format(Locale.US, if (isArabic) "%.1f م.ب" else "%.1f MB", mb)',
    'knowra.decimal(mb) + if (isArabic) " م.ب" else " MB"').replace(
    'String.format(Locale.US, if (isArabic) "%.0f ك.ب" else "%.0f KB", kb)',
    'kotlin.math.round(kb).toLong().toString() + if (isArabic) " ك.ب" else " KB"')
write(materials+'MaterialsOverviewAndSidebar',overview)

lib = clean(read(components+'MaterialsLibraryScreen'),['android.', 'java.', 'androidx.compose.ui.graphics.asImageBitmap',
    'com.example.data.ai.', 'com.example.data.local.BackgroundTaskEntity','com.example.domain.pdf.PdfPageRenderer'])
lib = cut(lib, '/**\n * In-memory LRU', '@Composable\nfun CreationPlusDropdownMenu')
lib = cut(lib, '    backgroundTasks: List<BackgroundTaskEntity>', '    isSignedIn:')
lib = re.sub(r'^.*(?:pdfPageRenderer[: ]|PlanMeter\(planUserId|\.tourAnchor\().*\n','',lib,flags=re.M)
lib = lib.replace('java.util.UUID.randomUUID().toString()', 'kotlin.uuid.Uuid.random().toString()')
lib = cut(lib,'    val cacheKey = remember(doc.id,', '        Box(\n            modifier = modifier.background(kindMeta.accent', '    run {\n')
write(components+'MaterialsLibraryScreen', lib)
nav = clean(read(workspace+'WorkspaceNavigation'),['com.example.ui.components.tourAnchor','com.example.ui.components.StudyTour'])
nav = re.sub(r'\.tourAnchor\([^)]*\)', '', nav)
write(workspace+'WorkspaceNavigation',nav+'\n'+section(read(workspace+'WorkspaceModels'),'enum class WorkspaceDestination','\n/**'))

def model(pkg, name, text):
    write(pkg.replace('.','/')+'/'+name, 'package com.example.'+pkg+'\n\n'+text+'\n')

model('data.local','PdfFileEntity',section(read('data/local/StudyLocalDao'),'const val UNFILED_SUBJECT_ID','\n')+'\n'+
    section(read('data/local/LocalEntities'),'data class PdfFileEntity','\n@Entity').replace('@PrimaryKey ','').replace(
        'System.currentTimeMillis()', 'kotlin.time.Clock.System.now().toEpochMilliseconds()'))
subject = section(read('data/remote/FirestoreModels'),'data class StudySubject','    @ServerTimestamp')
model('data.remote','StudySubject',subject.replace('@DocumentId ', '')+')')
model('domain.core','Lifecycle',section(read('domain/core/ScholarCanonicalModels'),'enum class ProcessingLifecycleStatus','\n/**'))
model('domain.pdf','Ingest',section(read('domain/pdf/PdfIngestionEngine'),'enum class IngestionStage','data class IngestionSummary'))
model('domain.pdf','Paper','private fun rgb(r:Int, g:Int, b:Int) = (255 shl 24) or (r shl 16) or (g shl 8) or b\n' +
    section(read('domain/pdf/NotebookPdfGenerator'),'enum class NotebookPaperTemplate','/**\n * Generates').replace('Color.rgb(', 'rgb('))
model('domain.background','DocumentPipelineSnapshot','data class DocumentPipelineSnapshot(val documentId:String, val lifecycleStatus: com.example.domain.core.ProcessingLifecycleStatus, val truthfulFraction:Float)')
model('domain.rag','Hits','data class UnifiedKnowledgeSearchItem(val citationLabel:String,val snippet:String)\ndata class UnifiedKnowledgeSearchResult(val items:List<UnifiedKnowledgeSearchItem>)')
folder = read('domain/core/SemesterFolder')
folder = cut(folder,'        fun decode','        /**','''        fun decode(json:String):List<SemesterFolder> = Json.parseToJsonElement(json).jsonArray.map {
            val f = it.jsonObject
            SemesterFolder(f.getValue("id").jsonPrimitive.content, f.getValue("name").jsonPrimitive.content,
                f.getValue("subjects").jsonArray.map { member -> member.jsonPrimitive.content }.toSet())
        }
        fun encode(folders:List<SemesterFolder>) = buildJsonArray {
            folders.forEach { folder -> add(buildJsonObject {
                put("id",folder.id)
                put("name",folder.name)
                put("subjects",buildJsonArray { folder.subjectIds.forEach { add(it) } })
            }) }
        }.toString()

''')
write('domain/core/SemesterFolder', folder.replace('package com.example.domain.core','package com.example.domain.core\nimport kotlinx.serialization.json.*'))

# Reuse the production phone tab bar and top bar from MainActivity.
main = read('MainActivity')
shell = section(main, '            val navItems: List<Triple<AppNavTab', '            val allActivePdfFiles by')
shell += section(main[main.index('            val allActivePdfFiles by'):],'            BoxWithConstraints(', '                    AnimatedContent(')
shell = shell.replace('prefs.language', 'language').replace('currentUser != null','signedIn')
write('Shell', '''package knowra
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.studioHairlineBorder
import com.example.core.*
''' + section(main,'private enum class AppNavTab','\n').replace('private','internal')+'''
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AndroidShell(language:AppLanguage, signedIn:Boolean, onSetShowAccountDialog:(Boolean)->Unit,
    tab:MutableState<AppNavTab>, content:@Composable (AppNavTab)->Unit) {
    val strings = stringsFor(language)
    var activeNavTab by tab
''' +shell+'''
                    Box(Modifier.fillMaxSize().padding(innerPadding)) { content(activeNavTab) }
                }
            }
}
''')
dialogs = read(components+'DialogsAndSheets')
write(components+'SubjectEditor',clean(uiImports(dialogs),['com.example.core.FileNameUtils'])+
      section(dialogs,'@OptIn(ExperimentalLayoutApi::class)','@Composable\nfun PickSubjectForPdfDialog'))
for name in ['data/remote/StudySubject.kt','data/local/PdfFileEntity.kt']:
    target = out / name
    target.write_text(target.read_text().replace('data class ', '@kotlinx.serialization.Serializable\ndata class ',1))
