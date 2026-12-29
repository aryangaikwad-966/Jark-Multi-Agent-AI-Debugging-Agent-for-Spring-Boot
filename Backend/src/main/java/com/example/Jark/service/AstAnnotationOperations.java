package com.example.Jark.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;

/**
 * Applies deterministic, plan-approved AST operations to Java source files.
 * Only {@code ADD_METHOD_ANNOTATION} with an allowlisted Spring annotation and
 * {@code ADD_CLASS_ANNOTATION} with an allowlisted Spring stereotype are
 * supported — arbitrary code can never be injected through a remediation plan.
 */
public final class AstAnnotationOperations {

    /**
     * Annotations Jark is allowed to add deterministically. Anything outside
     * this allowlist is rejected.
     */
    private static final Map<String, String> ANNOTATION_IMPORTS = Map.of(
            "PreAuthorize", "org.springframework.security.access.prepost.PreAuthorize",
            "Transactional", "org.springframework.transaction.annotation.Transactional",
            "Async", "org.springframework.scheduling.annotation.Async");

    /**
     * Class-level stereotypes Jark is allowed to add. A Spring bean class
     * missing its stereotype is never registered, so adding the missing
     * annotation is the fix for that bug class. Anything outside this
     * allowlist is rejected.
     */
    private static final Map<String, String> CLASS_ANNOTATION_IMPORTS = Map.of(
            "Service", "org.springframework.stereotype.Service",
            "Component", "org.springframework.stereotype.Component",
            "Repository", "org.springframework.stereotype.Repository",
            "RestController", "org.springframework.web.bind.annotation.RestController");

    private AstAnnotationOperations() {
    }

    /**
     * Applies every operation in the {@code operations} array to the given file.
     *
     * @throws IllegalStateException when an operation is unsupported, invalid,
     *         ambiguous, or produces no source change.
     */
    public static void apply(Path filePath, JsonNode operations) throws Exception {
        if (!operations.isArray() || operations.isEmpty()) {
            throw new IllegalStateException("Plan has no deterministic, approved AST operation");
        }
        CompilationUnit unit = StaticJavaParser.parse(filePath);
        boolean changed = false;
        for (JsonNode operation : operations) {
            String type = operation.path("type").asText();
            if ("ADD_METHOD_ANNOTATION".equals(type)) {
                changed |= applyMethodAnnotation(unit, operation);
            } else if ("ADD_CLASS_ANNOTATION".equals(type)) {
                changed |= applyClassAnnotation(unit, operation);
            } else {
                throw new IllegalStateException(
                        "Unsupported deterministic operation: " + type);
            }
        }
        if (!changed) {
            throw new IllegalStateException("Approved operation produced no source change");
        }
        Files.writeString(filePath, unit.toString());
    }

    private static boolean applyMethodAnnotation(CompilationUnit unit, JsonNode operation) {
        String methodName = operation.path("method").asText();
        String annotation = operation.path("annotation").asText();
        String annotationName = annotationName(annotation);
        String requiredImport = ANNOTATION_IMPORTS.get(annotationName);
        if (methodName.isBlank() || requiredImport == null
                || !isValidAnnotationLiteral(annotation, annotationName)) {
            throw new IllegalStateException("Invalid approved annotation operation: " + annotation);
        }
        List<MethodDeclaration> methods = unit.findAll(MethodDeclaration.class).stream()
                .filter(method -> method.getNameAsString().equals(methodName)).toList();
        if (methods.size() != 1) {
            throw new IllegalStateException("Expected exactly one target method for " + methodName);
        }
        MethodDeclaration method = methods.get(0);
        if (method.getAnnotations().stream()
                .noneMatch(existing -> existing.getNameAsString().equals(annotationName))) {
            method.addAnnotation(StaticJavaParser.parseAnnotation(
                    annotation.startsWith("@") ? annotation : "@" + annotation));
            unit.addImport(requiredImport);
            return true;
        }
        return false;
    }

    private static boolean applyClassAnnotation(CompilationUnit unit, JsonNode operation) {
        String className = operation.path("class").asText();
        String annotation = operation.path("annotation").asText();
        String annotationName = annotationName(annotation);
        String requiredImport = CLASS_ANNOTATION_IMPORTS.get(annotationName);
        if (className.isBlank() || requiredImport == null
                || !isValidAnnotationLiteral(annotation, annotationName)) {
            throw new IllegalStateException("Invalid approved class annotation operation: " + annotation);
        }
        List<ClassOrInterfaceDeclaration> classes = unit.findAll(ClassOrInterfaceDeclaration.class).stream()
                .filter(clazz -> clazz.getNameAsString().equals(className)).toList();
        if (classes.size() != 1) {
            throw new IllegalStateException("Expected exactly one target class for " + className);
        }
        ClassOrInterfaceDeclaration clazz = classes.get(0);
        if (clazz.getAnnotations().stream()
                .noneMatch(existing -> existing.getNameAsString().equals(annotationName))) {
            clazz.addAnnotation(StaticJavaParser.parseAnnotation(
                    annotation.startsWith("@") ? annotation : "@" + annotation));
            unit.addImport(requiredImport);
            return true;
        }
        return false;
    }

    private static String annotationName(String annotation) {
        int paren = annotation.indexOf('(');
        return (paren < 0 ? annotation : annotation.substring(0, paren)).trim();
    }

    /** Annotation must be a bare name, name() or name("literal") — no code injection. */
    private static boolean isValidAnnotationLiteral(String annotation, String name) {
        if (!annotation.startsWith(name)) {
            return false;
        }
        String rest = annotation.substring(name.length()).trim();
        return rest.isEmpty()
                || rest.matches("\\(\\s*\"[^\"\\\\]*\"\\s*\\)")
                || rest.equals("()");
    }
}
