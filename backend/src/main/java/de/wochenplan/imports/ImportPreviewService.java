package de.wochenplan.imports;

import java.net.URI;
import java.util.List;
import java.util.Objects;

/**
 * Imports a public recipe page into a draft only. This service never persists a recipe
 * and does not infer a vegetarian designation.
 */
public final class ImportPreviewService {
    private final SecureRecipeFetcher fetcher;
    private final RecipeJsonLdParser parser;

    public ImportPreviewService() {
        this(new SecureRecipeFetcher(), new RecipeJsonLdParser());
    }

    ImportPreviewService(SecureRecipeFetcher fetcher, RecipeJsonLdParser parser) {
        this.fetcher = Objects.requireNonNull(fetcher);
        this.parser = Objects.requireNonNull(parser);
    }

    public ImportPreview preview(String url) {
        URI target = SecureRecipeFetcher.validateUri(url);
        SecureRecipeFetcher.FetchResult result = fetcher.fetchPage(target);
        String contentType = result.contentType().toLowerCase(java.util.Locale.ROOT);
        if (!contentType.startsWith("text/html")
                && !contentType.startsWith("application/xhtml+xml")
                && !contentType.startsWith("application/ld+json")) {
            throw new ImportException("PARSER", "Die Zielseite liefert kein unterstütztes Rezeptformat.");
        }

        RecipeJsonLdParser.ParsedRecipe parsed = parser.parse(result.body(), contentType);
        return createPreview(target, parsed);
    }

    private ImportPreview createPreview(URI source, RecipeJsonLdParser.ParsedRecipe parsed) {
        List<String> warnings = new java.util.ArrayList<>(parsed.warnings());
        warnings.add("Die vegetarische Eignung wird nicht automatisch geprüft. Bitte vor dem Speichern kontrollieren.");
        return new ImportPreview(parsed.name(), parsed.portions(), parsed.instructions(),
                source.toString(), "", parsed.ingredients(), warnings);
    }
}
