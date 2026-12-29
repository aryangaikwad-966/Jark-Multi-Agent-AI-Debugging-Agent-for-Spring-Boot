package com.example.Jark.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

class AstAnnotationOperationsTest {

    @TempDir
    Path dir;

    private Path javaFile(String content) throws Exception {
        Path file = dir.resolve("Sample.java");
        Files.writeString(file, content);
        return file;
    }

    private ArrayNode ops(ObjectMapper mapper, String method, String annotation) {
        ArrayNode ops = mapper.createArrayNode();
        ObjectNode op = ops.addObject();
        op.put("type", "ADD_METHOD_ANNOTATION");
        op.put("method", method);
        op.put("annotation", annotation);
        return ops;
    }

    @Test
    void addsTransactionalAnnotationAndImport() throws Exception {
        Path file = javaFile("""
                package com.example;
                public class Sample {
                    public void saveOrder() { }
                }
                """);
        AstAnnotationOperations.apply(file, ops(new ObjectMapper(), "saveOrder", "Transactional"));
        String source = Files.readString(file);
        assertTrue(source.contains("@Transactional"));
        assertTrue(source.contains("org.springframework.transaction.annotation.Transactional"));
    }

    @Test
    void addsPreAuthorizeWithRoleArgument() throws Exception {
        Path file = javaFile("""
                package com.example;
                public class Sample {
                    public void deleteUser() { }
                }
                """);
        AstAnnotationOperations.apply(file,
                ops(new ObjectMapper(), "deleteUser", "PreAuthorize(\"hasRole('ADMIN')\")"));
        String source = Files.readString(file);
        assertTrue(source.contains("@PreAuthorize(\"hasRole('ADMIN')\")"));
    }

    @Test
    void rejectsNonAllowlistedAnnotation() {
        assertThrows(IllegalStateException.class, () -> AstAnnotationOperations.apply(
                javaFile("class A { void m() {} }"),
                ops(new ObjectMapper(), "m", "SuppressWarnings(\"x\")")));
    }

    @Test
    void rejectsInjectionViaAnnotationArguments() {
        assertThrows(IllegalStateException.class, () -> AstAnnotationOperations.apply(
                javaFile("class A { void m() {} }"),
                ops(new ObjectMapper(), "m", "Transactional(readOnly = true); System.exit(0);//")));
    }

    @Test
    void rejectsUnknownOperationType() {
        ObjectMapper mapper = new ObjectMapper();
        ArrayNode ops = mapper.createArrayNode();
        ObjectNode op = ops.addObject();
        op.put("type", "RUN_SHELL_COMMAND");
        assertThrows(IllegalStateException.class,
                () -> AstAnnotationOperations.apply(javaFile("class A {}"), ops));
    }

    @Test
    void isIdempotentWhenAnnotationAlreadyPresent() {
        // Second application produces no change -> IllegalStateException, not duplicate annotation
        Path file;
        try {
            file = javaFile("""
                    package com.example;
                    import org.springframework.transaction.annotation.Transactional;
                    public class Sample {
                        @Transactional
                        public void save() { }
                    }
                    """);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        assertThrows(IllegalStateException.class, () -> AstAnnotationOperations.apply(
                file, ops(new ObjectMapper(), "save", "Transactional")));
    }

    private ArrayNode classOps(ObjectMapper mapper, String className, String annotation) {
        ArrayNode ops = mapper.createArrayNode();
        ObjectNode op = ops.addObject();
        op.put("type", "ADD_CLASS_ANNOTATION");
        op.put("class", className);
        op.put("annotation", annotation);
        return ops;
    }

    @Test
    void addsServiceAnnotationAndImportToClass() throws Exception {
        Path file = javaFile("""
                package com.example;
                public class OrderService {
                    public void placeOrder() { }
                }
                """);
        AstAnnotationOperations.apply(file, classOps(new ObjectMapper(), "OrderService", "Service"));
        String source = Files.readString(file);
        assertTrue(source.contains("@Service"));
        assertTrue(source.contains("org.springframework.stereotype.Service"));
    }

    @Test
    void addsRestControllerAnnotationAndImportToClass() throws Exception {
        Path file = javaFile("""
                package com.example;
                public class UserController {
                    public void getUser() { }
                }
                """);
        AstAnnotationOperations.apply(file, classOps(new ObjectMapper(), "UserController", "RestController"));
        String source = Files.readString(file);
        assertTrue(source.contains("@RestController"));
        assertTrue(source.contains("org.springframework.web.bind.annotation.RestController"));
    }

    @Test
    void rejectsNonAllowlistedClassAnnotation() {
        assertThrows(IllegalStateException.class, () -> AstAnnotationOperations.apply(
                javaFile("class A { void m() {} }"),
                classOps(new ObjectMapper(), "A", "Entity")));
    }

    @Test
    void rejectsClassAnnotationWhenClassMissing() {
        assertThrows(IllegalStateException.class, () -> AstAnnotationOperations.apply(
                javaFile("class A { void m() {} }"),
                classOps(new ObjectMapper(), "Missing", "Service")));
    }

    @Test
    void rejectsClassAnnotationWhenClassNameAmbiguous() {
        assertThrows(IllegalStateException.class, () -> AstAnnotationOperations.apply(
                javaFile("class A { class A { } }"),
                classOps(new ObjectMapper(), "A", "Service")));
    }

    @Test
    void isIdempotentWhenClassAnnotationAlreadyPresent() {
        Path file;
        try {
            file = javaFile("""
                    package com.example;
                    import org.springframework.stereotype.Service;
                    @Service
                    public class OrderService {
                        public void placeOrder() { }
                    }
                    """);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        assertThrows(IllegalStateException.class, () -> AstAnnotationOperations.apply(
                file, classOps(new ObjectMapper(), "OrderService", "Service")));
    }

    @Test
    void appliesMethodAndClassAnnotationsTogetherThenNoOpGuardStillWorks() throws Exception {
        Path file = javaFile("""
                package com.example;
                public class OrderService {
                    public void placeOrder() { }
                }
                """);
        ObjectMapper mapper = new ObjectMapper();
        ArrayNode ops = mapper.createArrayNode();
        ObjectNode methodOp = ops.addObject();
        methodOp.put("type", "ADD_METHOD_ANNOTATION");
        methodOp.put("method", "placeOrder");
        methodOp.put("annotation", "Transactional");
        ObjectNode classOp = ops.addObject();
        classOp.put("type", "ADD_CLASS_ANNOTATION");
        classOp.put("class", "OrderService");
        classOp.put("annotation", "Service");

        // Apply: both changes land in the source (the diff shows them).
        AstAnnotationOperations.apply(file, ops);
        String source = Files.readString(file);
        assertTrue(source.contains("@Transactional"));
        assertTrue(source.contains("@Service"));
        assertTrue(source.contains("org.springframework.transaction.annotation.Transactional"));
        assertTrue(source.contains("org.springframework.stereotype.Service"));

        // Re-apply: neither op changes anything, so the no-op guard fires
        // instead of duplicating annotations.
        assertThrows(IllegalStateException.class, () -> AstAnnotationOperations.apply(file, ops));
    }

    @Test
    void appliesClassAnnotationWhenMethodAnnotationIsAlreadyPresent() throws Exception {
        Path file = javaFile("""
                package com.example;
                import org.springframework.transaction.annotation.Transactional;
                public class OrderService {
                    @Transactional
                    public void placeOrder() { }
                }
                """);
        ObjectMapper mapper = new ObjectMapper();
        ArrayNode ops = mapper.createArrayNode();
        ObjectNode methodOp = ops.addObject();
        methodOp.put("type", "ADD_METHOD_ANNOTATION");
        methodOp.put("method", "placeOrder");
        methodOp.put("annotation", "Transactional");
        ObjectNode classOp = ops.addObject();
        classOp.put("type", "ADD_CLASS_ANNOTATION");
        classOp.put("class", "OrderService");
        classOp.put("annotation", "Service");

        // The method op is a no-op but the class op changes the file, so the
        // batch still succeeds.
        AstAnnotationOperations.apply(file, ops);
        assertTrue(Files.readString(file).contains("@Service"));
    }
}
