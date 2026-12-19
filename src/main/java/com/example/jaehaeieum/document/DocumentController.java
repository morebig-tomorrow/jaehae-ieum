package com.example.jaehaeieum.document;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reports/{id}/documents")
public class DocumentController {
    private final DocumentService documents;

    public DocumentController(DocumentService documents) {
        this.documents = documents;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentService.Response create(@PathVariable Long id,
            @RequestHeader(name = "Idempotency-Key", required = false) String key) {
        return documents.create(id, key);
    }

    @PostMapping("/{documentId}/confirm")
    public DocumentService.Response confirm(@PathVariable Long id, @PathVariable Long documentId) {
        return documents.confirm(id, documentId);
    }

    @GetMapping
    public List<DocumentService.Response> findAll(@PathVariable Long id) {
        return documents.findAll(id);
    }
}
