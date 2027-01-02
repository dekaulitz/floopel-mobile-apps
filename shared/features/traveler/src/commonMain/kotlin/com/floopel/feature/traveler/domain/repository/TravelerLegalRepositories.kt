package com.floopel.feature.traveler.domain.repository

import com.floopel.feature.traveler.domain.model.*

internal const val ConsentRequiredCode = "LEGAL_CONSENT_REQUIRED"

interface TravelerLegalRepository {
    suspend fun pending(locale: String): CatalogResult<List<LegalDocument>>
    suspend fun accept(document: LegalDocument, key: String, identityGeneration: Long): CatalogResult<Unit>
}

/** Gated writes pause before submission; dismissing consent keeps browsing available. */
interface TravelerConsentGate {
    suspend fun ensure(): CatalogResult<Unit>
}

/** Read-only access to the current published legal text; never records consent. */
interface TravelerLegalDocumentRepository {
 suspend fun current(type: String, locale: String): CatalogResult<LegalDocument>
 /** Never substitute the current document for the specific edition named by an inbox item. */
 suspend fun edition(type: String, version: String, locale: String): CatalogResult<LegalDocument> =
     CatalogResult.InvalidResponse
}
