plugins {
	java
	id("org.springframework.boot") version "4.2.0"
	id("io.spring.dependency-management") version "1.1.7"
	id("org.jooq.jooq-codegen-gradle") version "3.21.9"
}

group = "com.luna-erp"
version = "0.0.1-SNAPSHOT"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(25)
	}
}

repositories {
	mavenCentral()
}

dependencies {
	implementation("org.springframework.boot:spring-boot-starter")
	implementation("org.springframework.boot:spring-boot-starter-web")
	implementation("org.springframework.boot:spring-boot-starter-jdbc")
	implementation("org.springframework.boot:spring-boot-flyway")
	implementation("org.flywaydb:flyway-core")
	implementation("org.flywaydb:flyway-database-postgresql")
	implementation("org.postgresql:postgresql")
	implementation("org.jooq:jooq")
	jooqCodegen("org.jooq:jooq-meta-extensions:3.21.9")
	jooqCodegen("org.postgresql:postgresql")
	testImplementation("org.springframework.boot:spring-boot-starter-test")
	testImplementation("com.tngtech.archunit:archunit-junit5:1.5.1")
	testImplementation("org.testcontainers:testcontainers-junit-jupiter:2.0.5")
	testImplementation("org.testcontainers:testcontainers-postgresql:2.0.5")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

sourceSets {
	main {
		java {
			srcDir("build/generated-src/jooq/main")
		}
	}
}

tasks.named("compileJava") {
	dependsOn("jooqCodegen")
}

jooq {
	configuration {
		generator {
			database {
				name = "org.jooq.meta.extensions.ddl.DDLDatabase"
				properties {
					// FilePattern treats the value as ONE ant-style glob (no comma
					// splitting); "**" crosses the control/ and tenant/ folders.
					// A comma-separated list silently parses zero files.
					property {
						key = "scripts"
						value = "src/main/resources/db/migration/**/*.sql"
					}
					property {
						key = "sort"
						value = "semantic"
					}
					// Flyway applies these migrations to PostgreSQL, which folds
					// unquoted identifiers to lowercase. Generated code must match:
					// the DDL parser's default H2-style upper-casing renders quoted
					// uppercase SQL ("TENANT_REGISTRY") that PostgreSQL never
					// matches. "lower" emits quoted lowercase names.
					property {
						key = "defaultNameCase"
						value = "lower"
					}
				}
			}
			generate {
				isPojos = false
				isDaos = false
			}
			target {
				packageName = "com.luna_erp.app.platform.persistence.generated"
				directory = "build/generated-src/jooq/main"
			}
		}
	}
}

tasks.withType<Test> {
	useJUnitPlatform()
}
