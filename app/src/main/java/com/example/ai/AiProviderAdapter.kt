package com.example.ai

import kotlinx.coroutines.flow.Flow

interface AiProviderAdapter {
  val providerId: AiProviderId
  fun isConfigured(): Boolean
  fun stream(request: GatewayRequest): Flow<AiStreamEvent>
}
