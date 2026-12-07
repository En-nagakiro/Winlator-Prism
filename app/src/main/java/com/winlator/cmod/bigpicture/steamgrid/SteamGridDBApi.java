package com.winlator.cmod.bigpicture.steamgrid;

import retrofit2.Call;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.Path;
import retrofit2.http.Query;

public interface SteamGridDBApi {

    @GET("search/autocomplete/{term}")
    Call<SteamGridSearchResponse> searchGame(
            @Header("Authorization") String authHeader,
            @Path("term") String searchTerm
    );

    @GET("grids/game/{gameId}")
    Call<SteamGridGridsResponse> getGridsByGameId(
            @Header("Authorization") String authToken,
            @Path("gameId") int gameId,
            @Query("styles") String styles,           // Nullable: omit to fetch default top-voted grids
            @Query("dimensions") String dimensions,   // Example: "600x900"
            @Query("types") String types              // Example: "static"
    );

    @GET("heroes/game/{gameId}")
    Call<SteamGridGridsResponse> getHeroesByGameId(
            @Header("Authorization") String authToken,
            @Path("gameId") int gameId,
            @Query("dimensions") String dimensions,   // Example: "1920x620,3840x1240"
            @Query("types") String types              // Example: "static"
    );




}
