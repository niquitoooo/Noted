package com.noted.app.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import androidx.test.core.app.ApplicationProvider
import com.noted.app.data.db.NotesDatabase
import com.noted.app.data.html.NoteMarkdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileNotFoundException

/** Una carpeta del teléfono, como la que elige el usuario, guardada en [root]. */
private class FolderDocuments : DocumentsProvider() {
    private fun file(id: String) = if (id == "r") root else File(root, id.removePrefix("r/"))

    private fun mime(file: File) = if (file.isDirectory) Document.MIME_TYPE_DIR else {
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
    }

    private fun rows(projection: Array<String>?, ids: List<String>): Cursor {
        queries++
        val columns = projection ?: arrayOf(Document.COLUMN_DOCUMENT_ID)
        return MatrixCursor(columns).apply {
            ids.forEach { id ->
                addRow(columns.map {
                    when (it) {
                        Document.COLUMN_DOCUMENT_ID -> id
                        Document.COLUMN_DISPLAY_NAME -> file(id).name
                        Document.COLUMN_MIME_TYPE -> mime(file(id))
                        Document.COLUMN_LAST_MODIFIED -> file(id).lastModified()
                        else -> null
                    }
                })
            }
        }
    }

    override fun onCreate() = true
    override fun queryRoots(projection: Array<String>?): Cursor = MatrixCursor(arrayOf("x"))
    override fun queryDocument(id: String, projection: Array<String>?) = rows(projection, listOf(id))
    override fun queryChildDocuments(id: String, projection: Array<String>?, sort: String?) =
        rows(projection, file(id).listFiles()!!.sortedBy { it.name }.map { "$id/${it.name}" })
    override fun isChildDocument(parent: String, id: String) = id.startsWith(parent)
    override fun createDocument(parent: String, mime: String, name: String): String {
        val created = File(file(parent), name)
        if (mime == Document.MIME_TYPE_DIR) created.mkdirs() else check(created.createNewFile()) { "ya existe $name" }
        return "$parent/$name"
    }
    override fun openDocument(id: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        if (unreadable.isNotEmpty() && unreadable in id) throw FileNotFoundException(id)
        if ("attachments" in id) Thread.sleep(attachmentDelay)
        return ParcelFileDescriptor.open(file(id), ParcelFileDescriptor.parseMode(mode))
    }

    companion object {
        var root = File("/")
        var queries = 0
        var unreadable = ""
        var attachmentDelay = 0L
    }
}

/** Robolectric usa la consulta de cinco argumentos, que DocumentsProvider rechaza: la traduce. */
class FolderProvider : ContentProvider() {
    private val documents = FolderDocuments()
    override fun attachInfo(context: Context?, info: ProviderInfo?) {
        super.attachInfo(context, info)
        documents.attachInfo(context, info)
    }
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, where: String?, args: Array<String>?, sort: String?): Cursor? =
        documents.query(uri, projection, null as Bundle?, null)
    override fun getType(uri: Uri) = documents.getType(uri)
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, where: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?) = 0
    override fun call(method: String, arg: String?, extras: Bundle?) = documents.call(method, arg, extras)
    override fun openFile(uri: Uri, mode: String) = documents.openFile(uri, mode)
}

/** Exportar e importar de verdad, en una carpeta: lo que se pierde o cambia en la ida y vuelta. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class NoteIOFolderTest {
    @get:Rule val temp = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val repo = NotesRepository.get(context)
    private val tree = DocumentsContract.buildTreeDocumentUri("folder.test", "r")
    private val folder by lazy { temp.newFolder("export") }

    @Before
    fun setUp() {
        Robolectric.buildContentProvider(FolderProvider::class.java).create(ProviderInfo().apply {
            authority = "folder.test"
            exported = true
            grantUriPermissions = true
            readPermission = "android.permission.MANAGE_DOCUMENTS"
            writePermission = readPermission
        })
        FolderDocuments.unreadable = ""
        FolderDocuments.attachmentDelay = 0
        runBlocking { repo.awaitLoaded() }
        wipe()
    }

    private fun wipe() {
        repo.notes.value.map { it.id }.forEach { repo.deletePermanently(it) }
        repo.notebookIcons.value.keys.toList().forEach { repo.deleteNotebookPermanently(it) }
    }

    private fun export(dir: File = folder) = runBlocking(Dispatchers.IO) {
        FolderDocuments.root = dir
        NoteIO.exportAll(context, repo, tree)
    }

    private fun import(dir: File = folder) = runBlocking(Dispatchers.IO) {
        FolderDocuments.root = dir
        NoteIO.importFolder(context, repo, tree)
    }

    private fun note(id: String, title: String, text: String = "texto", notebook: String? = null, updated: Long = 1000) =
        repo.upsert(Note(id = id, title = title, body = NoteMarkdown.toHtml(text, emptyList()), notebook = notebook, updatedAt = updated))

    private fun attach(noteId: String, name: String): Attachment = runBlocking {
        val source = temp.newFile().apply { writeText("contenido") }
        val attachment = repo.addAttachment(noteId, Uri.fromFile(source), name, "application/pdf")!!
        repo.update(noteId) {
            it.copy(body = it.body + NoteMarkdown.toHtml(NoteMarkdown.attachmentToken(attachment), it.attachments))
        }
        attachment
    }

    private fun text(id: String) = repo.findNote(id)!!.let { NoteMarkdown.fromHtml(it.body, it.attachments, it.bookmarks) }

    @Test
    fun `de una nota renombrada vuelve la version nueva`() {
        for ((before, after) in listOf("Alfa" to "Zeta", "Zeta" to "Alfa")) {
            val dir = temp.newFolder()
            wipe()
            note("a1", before, "viejo", updated = 1000)
            export(dir)
            note("a1", after, "nuevo", updated = 2000)
            export(dir)
            wipe()
            val result = import(dir)
            assertEquals(listOf(after), repo.notes.value.map { it.title })
            assertEquals("nuevo", text("a1"))
            assertEquals(1, result.outdated)
        }
    }

    @Test
    fun `una nota borrada no vuelve, y una restaurada si`() {
        note("b1", "Queda", "[Borrada](noted://note/b2)")
        note("b2", "Borrada")
        export()
        repo.moveToTrash("b2")
        export()
        repo.restore("b2")
        export()
        wipe()
        assertEquals(2, import().notes)

        repo.deletePermanently("b2")
        export()
        wipe()
        assertEquals(1, import().outdated)
        assertEquals(listOf("Queda"), repo.notes.value.map { it.title })
        // El enlace a la borrada no se convierte en un adjunto.
        assertEquals(emptyList<Attachment>(), repo.findNote("b1")!!.attachments)
    }

    @Test
    fun `las notas que otro aparato exporto en la misma carpeta se importan`() {
        File(folder, "Otra.md").writeText(
            "---\nid: otro1\ntitle: Otra\ncreated: 1970-01-01T00:00:01Z\nupdated: 1970-01-01T00:00:01Z\n---\n\nhola"
        )
        note("c1", "Mia")
        export()
        wipe()
        assertEquals(2, import().notes)
    }

    @Test
    fun `una nota a medio importar no se guarda`() = runBlocking {
        note("d1", "Entera", "importante")
        attach("d1", "x.pdf")
        export()
        wipe()
        repo.flushAndWait()
        FolderDocuments.attachmentDelay = 1200
        val running = async(Dispatchers.IO) { import() }
        fun saved() = NotesDatabase.get(context).openHelper.writableDatabase
            .query("select title from note where id = 'd1'").use { if (it.moveToFirst()) it.getString(0) else null }
        while (repo.findNote("d1") == null) delay(10)
        delay(600)
        assertEquals("", repo.findNote("d1")!!.title)
        assertNull(saved())
        running.await()
        repo.flushAndWait()
        assertEquals("Entera", saved())
    }

    @Test
    fun `un adjunto que no se pudo leer se avisa y se reintenta`() {
        note("e1", "Nota", "arriba")
        attach("e1", "x.pdf")
        export()
        wipe()
        FolderDocuments.unreadable = "x.pdf"
        assertEquals(1, import().failed)
        FolderDocuments.unreadable = ""
        val again = import()
        assertEquals(0, again.failed)
        assertEquals(1, again.attachments)
        val saved = repo.findNote("e1")!!.attachments.single()
        assertEquals("x.pdf", saved.name)
        assertEquals("arriba\n[x.pdf](noted://att/${saved.id})", text("e1"))
        // Ya está completa: otra importación no lo duplica.
        assertEquals(0, import().attachments)
    }

    @Test
    fun `los enlaces y el codigo vuelven iguales`() {
        val markdown = listOf(
            "llamar [Ana](tel:+5491112345678)", "mapa [casa](geo:0,0)", "ver [pagina](interna) fin",
            "```", "val y = lista[i](x)", "```", "inline `f[0](a)` fin", "[web](https://a.com/x)", "```", "sin cerrar"
        ).joinToString("\n")
        note("f1", "Corchetes", markdown)
        attach("f1", "x.pdf")
        // Nombres que el código nombra como si fueran enlaces.
        File(folder, "x").writeText("")
        File(folder, "a").writeText("")
        val before = repo.findNote("f1")!!.body
        val oldId = repo.findNote("f1")!!.attachments.single().id
        export()
        wipe()
        assertEquals(1, import().attachments)
        assertEquals(before.replace(oldId, repo.findNote("f1")!!.attachments.single().id), repo.findNote("f1")!!.body)
    }

    @Test
    fun `un adjunto que falta al exportar cuenta como falla`() {
        note("g1", "Nota")
        repo.attachmentFile(attach("g1", "x.pdf")).delete()
        assertEquals(1, export().failed)
    }

    @Test
    fun `elegir la carpeta de arriba da lo mismo`() {
        note("h1", "Suelta")
        note("h2", "Con cuaderno", notebook = "Casa")
        attach("h1", "x.pdf")
        repo.createNotebook("Vacío")
        export(temp.newFolder("arriba", "NotedExport"))
        wipe()
        val result = import(File(temp.root, "arriba"))
        assertEquals(2, result.notes)
        assertNull(repo.findNote("h1")!!.notebook)
        assertEquals("x.pdf", repo.findNote("h1")!!.attachments.single().name)
        assertEquals(setOf("Casa", "Vacío"), repo.notebookIcons.value.keys)
    }

    @Test
    fun `lo que esta en la papelera no se exporta`() {
        note("i1", "Queda", notebook = "Casa")
        note("i2", "Se va", notebook = "Viejo")
        repo.trashNotebook("Viejo")
        assertEquals(1, export().notes)
        wipe()
        import()
        assertEquals(listOf("Queda"), repo.notes.value.map { it.title })
        assertEquals(setOf("Casa"), repo.notebookIcons.value.keys)
    }

    @Test
    fun `un nombre largo vuelve entero`() {
        val name = "Presupuesto ".repeat(8) + "[final] (1).pdf"
        note("j1", "Nota")
        attach("j1", name)
        export()
        assertTrue(File(folder, "attachments").list()!!.single().endsWith(".pdf"))
        wipe()
        import()
        assertEquals(name, repo.findNote("j1")!!.attachments.single().name)
    }

    @Test
    fun `los nombres cortados por versiones anteriores tambien`() {
        val name = "a".repeat(90) + ".pdf"
        assertEquals(name, NoteIO.importedAttachmentName("attachments/1a2b3c4d_x", "1a2b3c4d_" + "a".repeat(80), name))
        // Un texto de enlace cambiado a mano no es el nombre.
        assertEquals("x.pdf", NoteIO.importedAttachmentName("attachments/1a2b3c4d_x.pdf", "1a2b3c4d_x.pdf", "mi archivo"))
    }

    @Test
    fun `un cuaderno que ya existe no se repite con otras mayusculas`() {
        note("k1", "Una", notebook = "Casa")
        File(folder, "n.md").writeText("---\ntitle: Dos\nnotebook: casa\n---\n\nhola")
        import()
        assertEquals(listOf("Casa", "Casa"), repo.notes.value.map { it.notebook })
        assertEquals(setOf("Casa"), repo.notebookIcons.value.keys)
    }

    @Test
    fun `los archivos vacios e ilegibles no cuentan como existentes`() {
        File(folder, "vacio.md").writeText("")
        File(folder, "ilegible.md").writeText("hola")
        FolderDocuments.unreadable = "ilegible"
        assertEquals(NoteIO.ImportResult(0, 0, 0, failed = 1, empty = 1), import())
    }

    @Test
    fun `exportar no consulta cada archivo por cada adjunto`() {
        note("l1", "Muchos")
        repeat(40) { attach("l1", "f$it.pdf") }
        export()
        FolderDocuments.queries = 0
        export()
        assertTrue("consultas: ${FolderDocuments.queries}", FolderDocuments.queries < 200)
        assertEquals(40, File(folder, "attachments").list()!!.size)
    }

    @Test
    fun `no hay tope de notas ni de archivos`() {
        repeat(2100) { File(folder, "n$it.txt").writeText("hola $it") }
        val files = File(folder, "a-archivos").apply { mkdirs() }
        repeat(4000) { File(files, "f$it.bin").createNewFile() }
        assertEquals(2100, import().notes)
    }

    @Test
    fun `las notas y los cuadernos vuelven en el mismo orden`() {
        listOf("Uno", "Dos", "Tres").forEach { repo.createNotebook(it) }
        (1..4).forEach { note("m$it", "N$it", notebook = if (it == 2) "Dos" else null) }
        listOf("m3", "m1", "m4", "m2").forEachIndexed { i, id -> repo.update(id) { it.copy(sortOrder = i.toLong()) } }
        repo.togglePin("m4")
        val notes = repo.notes.value.map { it.title }
        val notebooks = repo.notebookOrder.value
        export()
        wipe()
        import()
        assertEquals(notes, repo.notes.value.map { it.title })
        assertEquals(notebooks, repo.notebookOrder.value)
        repo.togglePin("m4")
        assertFalse(repo.findNote("m4")!!.pinned)
    }
}
