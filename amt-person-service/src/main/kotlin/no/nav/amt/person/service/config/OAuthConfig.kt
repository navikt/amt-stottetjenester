package no.nav.amt.person.service.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.ClientHttpRequestFactory
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService
import org.springframework.security.oauth2.client.endpoint.RestClientClientCredentialsTokenResponseClient
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.oauth2.client.web.client.support.OAuth2RestClientHttpServiceGroupConfigurer
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter
import org.springframework.web.client.RestClient

@Configuration(proxyBeanMethods = false)
class OAuthConfig {
    @Bean
    fun clientCredentialsTokenResponseClient(requestFactory: ClientHttpRequestFactory) =
        RestClientClientCredentialsTokenResponseClient().apply {
            setRestClient(
                RestClient
                    .builder()
                    .requestFactory(requestFactory)
                    .configureMessageConverters { it.addCustomConverter(OAuth2AccessTokenResponseHttpMessageConverter()) }
                    .defaultStatusHandler(
                        { it.isError },
                        { request, response ->
                            OAuth2ErrorResponseErrorHandler().handleError(
                                request.uri,
                                request.method,
                                response,
                            )
                        },
                    ).build(),
            )
        }

    @Bean
    fun oauth2AuthorizedClientManager(
        clientRegistrationRepository: ClientRegistrationRepository,
        authorizedClientService: OAuth2AuthorizedClientService,
        tokenClient: RestClientClientCredentialsTokenResponseClient,
    ): OAuth2AuthorizedClientManager = AuthorizedClientServiceOAuth2AuthorizedClientManager(
        clientRegistrationRepository,
        authorizedClientService,
    ).apply {
        setAuthorizedClientProvider(
            OAuth2AuthorizedClientProviderBuilder
                .builder()
                .clientCredentials { it.accessTokenResponseClient(tokenClient) }
                .build(),
        )
    }

    @Bean
    fun oauth2Configurer(manager: OAuth2AuthorizedClientManager) = OAuth2RestClientHttpServiceGroupConfigurer.from(manager)
}
