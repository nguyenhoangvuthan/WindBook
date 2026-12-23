package dev.kent.windbook.reader

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.data.Container
import org.readium.r2.shared.util.resource.InMemoryResource
import org.readium.r2.shared.util.resource.Resource
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CaseInsensitiveImagesTest {
    private class Files(vararg paths: String) : Container<Resource> {
        private val files = paths.associateBy { Url.fromDecodedPath(it)!! }
        override val entries: Set<Url> get() = files.keys
        override fun get(url: Url): Resource? = files[url]?.let { InMemoryResource(it.toByteArray()) }
        override fun close() = Unit
    }

    /** The path of the file that was served, or null. */
    private suspend fun Container<Resource>.served(path: String): String? =
        get(Url.fromDecodedPath(path)!!)?.read()?.getOrNull()?.let { String(it) }

    @Test fun exactNameWins() = runTest {
        val images = CaseInsensitiveImages(Files("a.png", "A.png"))
        assertEquals("a.png", images.served("a.png"))
        assertEquals("A.png", images.served("A.png"))
    }

    @Test fun singleCaseVariantIsServed() = runTest {
        val images = CaseInsensitiveImages(Files("Images/Pic.JPG", "Images/Ảnh Bìa.png"))
        assertEquals("Images/Pic.JPG", images.served("images/pic.jpg"))
        assertEquals("Images/Ảnh Bìa.png", images.served("images/ảnh bìa.png"))
    }

    @Test fun ambiguousVariantsAreNotGuessed() = runTest {
        assertNull(CaseInsensitiveImages(Files("Pic.jpg", "PIC.jpg")).served("pic.jpg"))
    }

    @Test fun onlyImagesAreRetried() = runTest {
        assertNull(CaseInsensitiveImages(Files("C1.xhtml")).served("c1.xhtml"))
    }

    @Test fun missingImageStaysMissing() = runTest {
        assertNull(CaseInsensitiveImages(Files("other.png")).served("pic.png"))
    }
}
