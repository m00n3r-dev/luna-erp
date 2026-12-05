package com.luna_erp.app.platform.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.stereotype.Repository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Transaction and layering conventions (architecture decisions §5, §13; roadmap
 * P4-002). Enforces what the codebase already does by hand so future business
 * modules inherit the rules automatically:
 *
 * <ul>
 *   <li>Application services own every transaction boundary — {@code @Transactional}
 *       appears only on service classes and their methods.</li>
 *   <li>Controllers and web-layer code never reach persistence directly.</li>
 *   <li>Generated jOOQ classes are used only by repositories (feature packages)
 *       and the persistence infrastructure package — never by services, API
 *       models, or other layers.</li>
 * </ul>
 *
 * <p>Rules over not-yet-existing layers (the web layer) allow an empty check so
 * they activate the moment that layer appears. Test classes are excluded:
 * integration tests intentionally hand-build datasources and repositories
 * against real PostgreSQL.</p>
 */
@AnalyzeClasses(
        packages = "com.luna_erp.app",
        importOptions = ImportOption.DoNotIncludeTests.class)
class TransactionAndLayeringArchitectureTest {

    @ArchTest
    static final ArchRule transactionalMethodsLiveOnlyInServices = methods()
            .that().areAnnotatedWith(Transactional.class)
            .should().beDeclaredInClassesThat().areAnnotatedWith(Service.class)
            .because("application services own transaction boundaries "
                    + "(architecture decisions §5)");

    @ArchTest
    static final ArchRule transactionalClassesAreServices = classes()
            .that().areAnnotatedWith(Transactional.class)
            .should().beAnnotatedWith(Service.class)
            .allowEmptyShould(true)
            .because("transaction boundaries belong to application services; "
                    + "no class-level @Transactional exists yet (method-level is "
                    + "the convention), so this activates when one appears");

    @ArchTest
    static final ArchRule repositoriesDoNotOwnTransactions = methods()
            .that().areAnnotatedWith(Transactional.class)
            .should().beDeclaredInClassesThat().areNotAnnotatedWith(Repository.class)
            .because("repositories are simple persistence components; application "
                    + "services own transaction boundaries (roadmap P4-002)");

    @ArchTest
    static final ArchRule apiLayerNeverTouchesPersistence = noClasses()
            .that().resideInAnyPackage("..web..", "..api..", "..dto..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..persistence..", "org.jooq..")
            .allowEmptyShould(true)
            .because("controllers and API DTOs call application services, never "
                    + "persistence (architecture decisions §2.6, §13); those layers "
                    + "do not exist yet, so this activates with their first class");

    @ArchTest
    static final ArchRule generatedJooqClassesStayWithRepositories = noClasses()
            .that().resideOutsideOfPackage("com.luna_erp.app.platform.persistence..")
            .and().areNotAnnotatedWith(Repository.class)
            .should().dependOnClassesThat()
            .resideInAPackage("com.luna_erp.app.platform.persistence.generated..")
            .because("generated jOOQ classes are the internal type-safe SQL layer: "
                    + "feature repositories translate records to domain types, and "
                    + "nothing else (services, API models) may see them "
                    + "(architecture decisions §4, §5, §13)");
}
