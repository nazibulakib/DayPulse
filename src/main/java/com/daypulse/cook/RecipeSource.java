package com.daypulse.cook;

import com.daypulse.util.NetworkUnavailableException;
import com.daypulse.util.ParseFailedException;

import java.util.List;
import java.util.Optional;

/**
 * Unified recipe retrieval contract implemented by {@link TheMealDbRecipeSource}
 * and {@link RecipeScraper}.
 */
public interface RecipeSource {

    String getSourceName();

    boolean worksOffline();

    List<Recipe> search(String query) throws NetworkUnavailableException, ParseFailedException;

    Optional<Recipe> findByIdOrUrl(String idOrUrl) throws NetworkUnavailableException, ParseFailedException;
}
