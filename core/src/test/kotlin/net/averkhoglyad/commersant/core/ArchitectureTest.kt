import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import org.junit.jupiter.api.Test

class ArchitectureTest {

    private val classes = ClassFileImporter()
        .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
        .importPackages("net.averkhoglyad.commersant.core")

    @Test
    fun `domain does not depend on application or ports`() {
        noClasses()
            .that().resideInAPackage("..core.domain..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..core.application..", "..core.ports..")
            .check(classes)
    }

    @Test
    fun `ports do not depend on application`() {
        noClasses()
            .that().resideInAPackage("..core.ports..")
            .should().dependOnClassesThat()
            .resideInAPackage("..core.application..")
            .check(classes)
    }
}
