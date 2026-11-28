package com.askyourcode.app.ingestion;

import com.askyourcode.app.ingestion.dto.CodeChunkDto;
import com.askyourcode.app.ingestion.model.CodeChunkEntity;
import com.askyourcode.app.ingestion.model.FileEntity;
import com.askyourcode.app.ingestion.model.RepositoryEntity;
import com.askyourcode.app.ingestion.repo.CodeChunkRepository;
import com.askyourcode.app.ingestion.repo.FileEntityRepository;
import com.askyourcode.app.ingestion.validation.IndexedRepositoryLookup;
import com.askyourcode.app.ingestion.validation.InvalidRequestException;
import com.askyourcode.app.ingestion.validation.RequestValidation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

@RestController
public class CodeChunkController {

    private final FileEntityRepository fileRepo;
    private final CodeChunkRepository chunkRepo;
    private final IndexedRepositoryLookup repositoryLookup;

    public CodeChunkController(FileEntityRepository fileRepo, CodeChunkRepository chunkRepo,
                               IndexedRepositoryLookup repositoryLookup) {
        this.repositoryLookup = repositoryLookup;
        this.fileRepo = fileRepo;
        this.chunkRepo = chunkRepo;
    }

    @GetMapping("/api/chunks")
    public List<CodeChunkDto> getChunksByRepositoryPath(
            @RequestParam String repositoryPath,
            @RequestParam(required = false) String fileRelativePath,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        if (page < 0) {
            throw InvalidRequestException.badRequest("page", "page must be 0 or greater.");
        }
        if (size < 1 || size > RequestValidation.MAX_PAGE_SIZE) {
            throw InvalidRequestException.badRequest("size", "size must be between 1 and " + RequestValidation.MAX_PAGE_SIZE + ".");
        }
        if (fileRelativePath != null && fileRelativePath.isBlank()) {
            fileRelativePath = null; // a blank filter means "all files", as before
        }
        if (fileRelativePath != null) {
            fileRelativePath = RequestValidation.requireRelativeFilePath("fileRelativePath", fileRelativePath);
        }
        RepositoryEntity repo = repositoryLookup.require(repositoryPath);

        if (fileRelativePath != null) {
            var fileOpt = fileRepo.findByRepositoryAndRelativePath(repo, fileRelativePath);
            if (fileOpt.isEmpty()) return List.of();
            var file = fileOpt.get();
            var pageReq = org.springframework.data.domain.PageRequest.of(page, size);
            var chunkPage = chunkRepo.findByFile(file, pageReq);
            List<CodeChunkDto> out = new ArrayList<>();
            for (CodeChunkEntity c : chunkPage.getContent()) {
                out.add(new CodeChunkDto(c.getId(), file.getRelativePath(), c.getSymbolName(), c.getSymbolType(), c.getStartLine(), c.getEndLine(), c.getContent()));
            }
            return out;
        }

        // no file filter: collect all chunks and apply simple pagination
        List<FileEntity> files = fileRepo.findByRepository(repo);
        List<CodeChunkDto> all = new ArrayList<>();
        for (FileEntity f : files) {
            List<CodeChunkEntity> chunks = chunkRepo.findByFile(f);
            for (CodeChunkEntity c : chunks) {
                all.add(new CodeChunkDto(c.getId(), f.getRelativePath(), c.getSymbolName(), c.getSymbolType(), c.getStartLine(), c.getEndLine(), c.getContent()));
            }
        }

        long from = (long) page * size;
        if (from >= all.size()) return List.of();
        int to = (int) Math.min(all.size(), from + size);
        return all.subList((int) from, to);
    }
}
