package np.spend

import org.junit.Assert.*
import org.junit.Test

class SourcesTest {
    @Test fun knownWallet() = assertEquals("esewa", Sources.match("com.f1soft.esewa"))
    @Test fun unrelatedAppIgnored() = assertNull(Sources.match("com.whatsapp"))
}
