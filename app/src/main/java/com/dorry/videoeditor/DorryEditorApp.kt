package com.dorry.videoeditor

import android.app.Application
import com.dorry.videoeditor.export.Exporter
import com.dorry.videoeditor.model.ProjectManager

class DorryEditorApp : Application() {
    val projectManager: ProjectManager by lazy { ProjectManager(this) }
    val exporter: Exporter by lazy { Exporter(this) }
}
