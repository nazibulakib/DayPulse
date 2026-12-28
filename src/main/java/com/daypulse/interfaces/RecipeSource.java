package com.daypulse.interfaces;

import com.daypulse.exception.NetworkUnavailableException;
import com.daypulse.exception.ParseFailedException;

import java.util.List;
import com.daypulse.model.Recipe;

/**
 * Unified recipe retrieval contract implemented by {@link TheMealDbRecipeSource}
 * and {@link RecipeScraper}.
 */
public interface RecipeSource {

    String getSourceName();

    boolean worksOffline();

    List<Recipe> search(String query) throws NetworkUnavailableException, ParseFailedException;

    Recipe findByIdOrUrl(String idOrUrl) throws NetworkUnavailableException, ParseFailedException;
}
