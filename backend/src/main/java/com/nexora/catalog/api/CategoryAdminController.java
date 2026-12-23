package com.nexora.catalog.api;

import com.nexora.catalog.api.CatalogDtos.CategoryDto;
import com.nexora.catalog.service.CategoryAdminService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Needs ADMIN (SecurityConfig). Everyone reads categories at GET /api/v1/categories. */
@RestController
@RequestMapping("/api/v1/admin/categories")
public class CategoryAdminController {

    public record CreateCategoryRequest(@NotBlank @Size(max = 120) String name, @Min(1) Long parentId) {
    }

    public record RenameCategoryRequest(@NotBlank @Size(max = 120) String name, @NotNull Integer version) {
    }

    private final CategoryAdminService categories;

    public CategoryAdminController(CategoryAdminService categories) {
        this.categories = categories;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryDto create(@Valid @RequestBody CreateCategoryRequest request) {
        return categories.create(request.name(), request.parentId());
    }

    /** version is the one the category had when it was read; 409 if somebody changed it since. The slug stays, so links keep working. */
    @PatchMapping("/{categoryId}")
    public CategoryDto rename(@PathVariable @Min(1) Long categoryId, @Valid @RequestBody RenameCategoryRequest request) {
        return categories.rename(categoryId, request.name(), request.version());
    }
}
