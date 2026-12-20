package com.example.data.network

import com.example.data.model.DriveAboutResponse
import com.example.data.model.DriveFileListResponse
import retrofit2.http.GET
import retrofit2.http.Query

interface DriveApiService {

    @GET("files")
    suspend fun listFiles(
        @Query("q") query: String,
        @Query("fields") fields: String = DEFAULT_FILE_FIELDS,
        @Query("orderBy") orderBy: String = "folder,modifiedTime desc",
        @Query("pageSize") pageSize: Int = 60,
        @Query("pageToken") pageToken: String? = null,
        @Query("supportsAllDrives") supportsAllDrives: Boolean = true,
        @Query("includeItemsFromAllDrives") includeItemsFromAllDrives: Boolean = true,
        @Query("spaces") spaces: String = "drive"
    ): DriveFileListResponse

    @GET("about")
    suspend fun getAbout(
        @Query("fields") fields: String = "user(displayName,emailAddress,photoLink)"
    ): DriveAboutResponse

    companion object {
        const val BASE_URL = "https://www.googleapis.com/drive/v3/"
        const val DEFAULT_FILE_FIELDS =
            "nextPageToken,files(id,name,mimeType,size,modifiedTime,thumbnailLink,hasThumbnail,parents,fileExtension,videoMediaMetadata(width,height,durationMillis),imageMediaMetadata(width,height))"
    }
}
