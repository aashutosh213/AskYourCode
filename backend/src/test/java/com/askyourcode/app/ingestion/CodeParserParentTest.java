package com.askyourcode.app.ingestion;

import com.askyourcode.app.ingestion.model.FileEntity;
import com.askyourcode.app.ingestion.model.RepositoryEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CodeParserParentTest {

    @Test
    void javaTypesGetHeaderChunksAndMembersKeepTheirEnclosingType(@TempDir Path tempDir) throws Exception {
        RepositoryEntity repository = new RepositoryEntity(tempDir.toString(), "fixture");
        FileEntity java = new FileEntity("AuthService.java", "AuthService.java", "java", 0, repository);
        Files.writeString(tempDir.resolve("AuthService.java"), String.join("\n",
                "public class AuthService {",
                "    private final int limit;",
                "    public AuthService(int limit) { this.limit = limit; }",
                "    public boolean validateToken(String token) { return true; }",
                "    public static class Helper {",
                "        void decode() { }",
                "    }",
                "}",
                ""));

        List<ParsedCodeSymbol> symbols = new CodeParserService(null).parseFiles(tempDir, List.of(java));

        ParsedCodeSymbol service = find(symbols, "AuthService", "class");
        assertThat(service.parentSymbol()).isNull();
        assertThat(service.startLine()).isEqualTo(1);
        // The header stops before the first member (the field on line 2).
        assertThat(service.endLine()).isEqualTo(1);
        assertThat(service.content()).contains("public class AuthService").doesNotContain("validateToken");

        assertThat(find(symbols, "validateToken", "method").parentSymbol()).isEqualTo("AuthService");
        assertThat(find(symbols, "AuthService", "constructor").parentSymbol()).isEqualTo("AuthService");

        ParsedCodeSymbol helper = find(symbols, "Helper", "class");
        assertThat(helper.parentSymbol()).isEqualTo("AuthService");
        assertThat(find(symbols, "decode", "method").parentSymbol()).isEqualTo("AuthService.Helper");
    }

    @Test
    void pythonNestedDefinitionsRecordTheirEnclosingClasses(@TempDir Path tempDir) throws Exception {
        RepositoryEntity repository = new RepositoryEntity(tempDir.toString(), "fixture");
        FileEntity python = new FileEntity("service.py", "service.py", "python", 0, repository);
        Files.writeString(tempDir.resolve("service.py"), String.join("\n",
                "class Outer:",
                "    class Inner:",
                "        def run(self):",
                "            return 1",
                "",
                "def top():",
                "    return 2",
                ""));

        List<ParsedCodeSymbol> symbols = new CodeParserService(null).parseFiles(tempDir, List.of(python));

        assertThat(find(symbols, "Inner", "class").parentSymbol()).isEqualTo("Outer");
        assertThat(find(symbols, "run", "def").parentSymbol()).isEqualTo("Outer.Inner");
        assertThat(find(symbols, "top", "def").parentSymbol()).isNull();
    }

    @Test
    void java21SyntaxIsParsedWithoutFailingTheIndexingJob(@TempDir Path tempDir) throws Exception {
        RepositoryEntity repository = new RepositoryEntity(tempDir.toString(), "fixture");
        FileEntity java = new FileEntity("Modern.java", "Modern.java", "java", 0, repository);
        Files.writeString(tempDir.resolve("Modern.java"), String.join("\n",
                "public record Modern(int value) {",
                "    String describe(Object o) {",
                "        return switch (o) {",
                "            case Integer i when i > 0 -> \"positive\";",
                "            default -> \"other\";",
                "        };",
                "    }",
                "}",
                ""));

        List<ParsedCodeSymbol> symbols = new CodeParserService(null).parseFiles(tempDir, List.of(java));

        assertThat(find(symbols, "Modern", "record").parentSymbol()).isNull();
        assertThat(find(symbols, "describe", "method").parentSymbol()).isEqualTo("Modern");
    }

    @Test
    void everyBackendSourceFileParses(@TempDir Path tempDir) throws Exception {
        // Dogfooding: the indexer must accept the code it is written in.
        Path sourceRoot = Path.of("src/main/java");
        RepositoryEntity repository = new RepositoryEntity(tempDir.toString(), "backend");
        List<FileEntity> files;
        try (var paths = Files.walk(sourceRoot)) {
            files = paths.filter(path -> path.toString().endsWith(".java"))
                    .map(path -> new FileEntity(sourceRoot.relativize(path).toString(),
                            path.getFileName().toString(), "java", 0, repository))
                    .toList();
        }

        var result = new CodeParserService(null).parse(sourceRoot, files);
        assertThat(result.skippedFiles()).isEmpty();
        assertThat(result.symbols()).isNotEmpty();
    }

    @Test
    void typeScriptMembersRecordTheirEnclosingClasses(@TempDir Path tempDir) throws Exception {
        RepositoryEntity repository = new RepositoryEntity(tempDir.toString(), "fixture");
        FileEntity ts = new FileEntity("service.ts", "service.ts", "typescript", 0, repository);
        Files.writeString(tempDir.resolve("service.ts"), String.join("\n",
                "export class AuthService {",
                "  validateToken(token: string): boolean {",
                "    return token.length > 0;",
                "  }",
                "}",
                "",
                "export interface Store {",
                "  save(item: string): void {",
                "  }",
                "}",
                "",
                "export function topLevel() {",
                "  return 1;",
                "}",
                ""));

        List<ParsedCodeSymbol> symbols = new CodeParserService(null).parseFiles(tempDir, List.of(ts));

        assertThat(find(symbols, "AuthService", "class").parentSymbol()).isNull();
        assertThat(find(symbols, "validateToken", "method").parentSymbol()).isEqualTo("AuthService");
        assertThat(find(symbols, "save", "method").parentSymbol()).isEqualTo("Store");
        // Declared after both blocks close, so no parent leaks into it.
        assertThat(find(symbols, "topLevel", "function").parentSymbol()).isNull();
    }

    @Test
    void javaScriptNestedClassesGetADottedParent(@TempDir Path tempDir) throws Exception {
        RepositoryEntity repository = new RepositoryEntity(tempDir.toString(), "fixture");
        FileEntity js = new FileEntity("outer.js", "outer.js", "javascript", 0, repository);
        Files.writeString(tempDir.resolve("outer.js"), String.join("\n",
                "class Outer {",
                "  run() {",
                "    class Inner {",
                "      step() {",
                "      }",
                "    }",
                "  }",
                "}",
                ""));

        List<ParsedCodeSymbol> symbols = new CodeParserService(null).parseFiles(tempDir, List.of(js));

        assertThat(find(symbols, "run", "method").parentSymbol()).isEqualTo("Outer");
        assertThat(find(symbols, "Inner", "class").parentSymbol()).isEqualTo("Outer");
        assertThat(find(symbols, "step", "method").parentSymbol()).isEqualTo("Outer.Inner");
    }

    @Test
    void aJavaSyntaxErrorSkipsOnlyThatFile(@TempDir Path tempDir) throws Exception {
        RepositoryEntity repository = new RepositoryEntity(tempDir.toString(), "fixture");
        FileEntity broken = new FileEntity("Broken.java", "Broken.java", "java", 0, repository);
        FileEntity valid = new FileEntity("Valid.java", "Valid.java", "java", 0, repository);
        Files.writeString(tempDir.resolve("Broken.java"), "public class Broken { void x( { }\n");
        Files.writeString(tempDir.resolve("Valid.java"), "public class Valid { void ok() { } }\n");

        var result = new CodeParserService(null).parse(tempDir, List.of(broken, valid));

        assertThat(result.skippedFiles()).singleElement().asString()
                .startsWith("Broken.java: Java syntax error");
        assertThat(result.symbols()).extracting(ParsedCodeSymbol::symbolName).contains("Valid", "ok");
        assertThat(result.symbols()).noneMatch(symbol -> symbol.file() == broken);
    }

    @Test
    void anUnreadableFileStillFailsParsing(@TempDir Path tempDir) {
        RepositoryEntity repository = new RepositoryEntity(tempDir.toString(), "fixture");
        FileEntity missing = new FileEntity("Missing.java", "Missing.java", "java", 0, repository);

        assertThatThrownBy(() -> new CodeParserService(null).parse(tempDir, List.of(missing)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Missing.java");
    }

    private static ParsedCodeSymbol find(List<ParsedCodeSymbol> symbols, String name, String type) {
        return symbols.stream()
                .filter(symbol -> symbol.symbolName().equals(name) && symbol.symbolType().equals(type))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing " + type + " " + name + " in " + symbols));
    }
}
