package com.nexora.catalog.service;

import com.nexora.audit.domain.AuditAction;
import com.nexora.audit.service.AuditService;
import com.nexora.catalog.api.CatalogDtos.CategoryDto;
import com.nexora.catalog.domain.Category;
import com.nexora.catalog.domain.CategoryRepository;
import com.nexora.common.api.ConflictException;
import com.nexora.common.api.InvalidRequestException;
import com.nexora.common.api.ResourceNotFoundException;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class CategoryAdminService {

    private final CategoryRepository categories;
    private final AuditService audit;

    public CategoryAdminService(CategoryRepository categories, AuditService audit) {
        this.categories = categories;
        this.audit = audit;
    }

    public CategoryDto create(String name, Long parentId) {
        String slug = slugOf(name);
        if (slug.isEmpty()) {
            throw new InvalidRequestException("name must contain a letter or a digit from A to Z or 0 to 9");
        }
        if (parentId != null && !categories.existsById(parentId)) {
            throw new ResourceNotFoundException("Category", parentId);
        }
        if (categories.findBySlug(slug).isPresent()) {
            throw new ConflictException("A category with the address name '" + slug + "' already exists");
        }
        Category category = categories.save(new Category(name.trim(), slug, parentId));
        audit.record(AuditAction.CATEGORY_CREATED, category.getId(), Map.of("name", category.getName(), "slug", slug));
        return CatalogService.toDto(category);
    }

    public CategoryDto rename(Long id, String name) {
        Category category = categories.findById(id).orElseThrow(() -> new ResourceNotFoundException("Category", id));
        String before = category.getName();
        if (!before.equals(name.trim())) {
            category.rename(name.trim());
            audit.record(AuditAction.CATEGORY_RENAMED, id, Map.of("before", before, "after", category.getName()));
        }
        return CatalogService.toDto(category);
    }

    /** "Café & Snacks" becomes "cafe-snacks". */
    static String slugOf(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFKD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }
}
