/*
 * Copyright 2023 Maestro Cloud Control LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */

package io.maestro3.agent.client;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import io.maestro3.agent.exception.ReadableAgentException;
import io.maestro3.agent.exception.RemoteServiceUnavailableException;
import io.maestro3.agent.http.TrackingHttpClientWrapper;
import io.maestro3.agent.http.tracker.IHttpRequestTracker;
import io.maestro3.agent.model.cloud.VCloud;
import io.maestro3.agent.ssl.FakeSSLConnectionSocketFactory;
import io.maestro3.sdk.exception.M3SdkException;
import io.maestro3.sdk.internal.util.Assert;
import org.apache.http.HttpException;
import org.apache.http.HttpResponse;
import org.apache.http.client.HttpClient;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.HttpDelete;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.client.methods.HttpPut;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.config.Registry;
import org.apache.http.config.RegistryBuilder;
import org.apache.http.conn.socket.ConnectionSocketFactory;
import org.apache.http.conn.socket.PlainConnectionSocketFactory;
import org.apache.http.entity.StringEntity;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.impl.conn.PoolingHttpClientConnectionManager;
import org.apache.http.util.EntityUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.util.Pair;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;


@Component
public class VCloudHttpClient implements IVCloudHttpClient {

    private static final Logger LOG = LoggerFactory.getLogger(VCloudHttpClient.class);
    private static final int MAX_CACHE_SIZE = 20;
    private static final int DEFAULT_TIMEOUT_SEC = 120;
    private static final int MAX_RETRY_ATTEMPTS = 5;
    private static final long INITIAL_BACKOFF_MS = 2000;
    private static final long MAX_BACKOFF_MS = 30000;

    private final Cache<String, Pair<VCloud, String>> tokensCache = CacheBuilder.newBuilder()
            .expireAfterWrite(30, TimeUnit.MINUTES)
            .maximumSize(10000)
            .build();
    private final Cache<String, HttpClient> httpClientsCache = CacheBuilder.newBuilder()
            .maximumSize(MAX_CACHE_SIZE)
            .build();


    private final IHttpRequestTracker requestTracker;

    @Autowired
    public VCloudHttpClient(IHttpRequestTracker requestTracker) {
        this.requestTracker = requestTracker;
    }

    @Override
    public void verifyCachedTokens() {
        ConcurrentMap<String, Pair<VCloud, String>> cacheMap = tokensCache.asMap();
        cacheMap.forEach((key, pair) -> {
            if (!isTokenValid(pair.getFirst(), pair.getSecond())) {
                tokensCache.invalidate(key);
            }
        });
    }

    @Override
    public String doGet(String url, VCloud cloud, Map<String, String> headers) {
        LOG.debug("Executing GET request \nurl: {} \nheaders: {}", url, headers);
        return executeWithRetry(() -> {
            HttpGet httpRequest = null;
            try {
                httpRequest = new HttpGet(url);
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    httpRequest.addHeader(entry.getKey(), entry.getValue());
                }
                HttpResponse response = executeRequest(httpRequest, cloud);

                String result = EntityUtils.toString(response.getEntity(), StandardCharsets.UTF_8);
                checkResponse(response, result);
                return result;
            } catch (IOException ex) {
                throw new RemoteServiceUnavailableException("Can't create connection to remote host. ", ex);
            } finally {
                if (Objects.nonNull(httpRequest)) {
                    httpRequest.releaseConnection();
                }
            }
        });
    }

    @Override
    public String doPost(String url, VCloud cloud, Map<String, String> headers, String body) {
        LOG.debug("Executing POST request \nurl: {} \nheaders: {} \nbody: {}", url, headers, body);
        return executeWithRetry(() -> {
            HttpPost httpRequest = null;
            try {
                httpRequest = new HttpPost(url);
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    httpRequest.addHeader(entry.getKey(), entry.getValue());
                }
                httpRequest.setEntity(new StringEntity(body));

                HttpResponse response = executeRequest(httpRequest, cloud);

                String result = EntityUtils.toString(response.getEntity());
                checkResponse(response, result);
                return result;
            } catch (IOException ex) {
                throw new RemoteServiceUnavailableException("Can't create connection to remote host. ", ex);
            } finally {
                if (Objects.nonNull(httpRequest)) {
                    httpRequest.releaseConnection();
                }
            }
        });
    }

    @Override
    public String doPut(String url, VCloud cloud, Map<String, String> headers, String body) {
        LOG.debug("Executing PUT request \nurl: {} \nheaders: {} \nbody: {}", url, headers, body);
        return executeWithRetry(() -> {
            HttpPut httpRequest = null;
            try {
                httpRequest = new HttpPut(url);
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    httpRequest.addHeader(entry.getKey(), entry.getValue());
                }
                httpRequest.setEntity(new StringEntity(body));

                HttpResponse response = executeRequest(httpRequest, cloud);

                String result = EntityUtils.toString(response.getEntity());
                checkResponse(response, result);
                return result;
            } catch (IOException ex) {
                throw new RemoteServiceUnavailableException("Can't create connection to remote host. ", ex);
            } finally {
                if (Objects.nonNull(httpRequest)) {
                    httpRequest.releaseConnection();
                }
            }
        });
    }

    @Override
    public String doDelete(String url, VCloud cloud, Map<String, String> headers) {
        LOG.debug("Executing DELETE request \nurl: {} \nheaders: {}", url, headers);
        return executeWithRetry(() -> {
            HttpDelete httpRequest = null;
            try {
                httpRequest = new HttpDelete(url);
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    httpRequest.addHeader(entry.getKey(), entry.getValue());
                }

                HttpResponse response = executeRequest(httpRequest, cloud);

                String result = EntityUtils.toString(response.getEntity());
                checkResponse(response, result);
                return result;
            } catch (IOException ex) {
                throw new RemoteServiceUnavailableException("Can't create connection to remote host. ", ex);
            } finally {
                if (Objects.nonNull(httpRequest)) {
                    httpRequest.releaseConnection();
                }
            }
        });
    }

    @Override
    public String getAuthToken(VCloud vCloud, int timeout, boolean force) {
        Assert.isTrue(timeout != 0, "timeout isn't 0");
        synchronized (tokensCache) {
            String key = vCloud.getServer() + "::" + vCloud.getUsername();
            if (!force) {
                Pair<VCloud, String> tokenHolder = tokensCache.getIfPresent(key);
                if (tokenHolder != null) {
                    return tokenHolder.getSecond();
                }
            }
            tokensCache.invalidate(key);
            String token = getVCloudAuthToken(vCloud);
            if (token != null) {
                tokensCache.put(key, Pair.of(vCloud, token));
            }
            return token;
        }
    }

    @Override
    public String getAuthToken(VCloud vCloud, boolean force) {
        return getAuthToken(vCloud, DEFAULT_TIMEOUT_SEC, force);
    }

    private HttpResponse executeRequest(HttpUriRequest httpRequest, VCloud cloud) throws IOException {
        httpRequest.addHeader(VCloudDirectorApiConstants.CLOUD_AUTHORIZATION_TOKEN_HEADER, getAuthToken(cloud, false));
        HttpResponse res = getHttpClient(cloud).execute(httpRequest);
        int responseCode = res.getStatusLine().getStatusCode();
        if (responseCode == 401) {
            EntityUtils.toString(res.getEntity());
            httpRequest.addHeader(VCloudDirectorApiConstants.CLOUD_AUTHORIZATION_TOKEN_HEADER, getAuthToken(cloud, true));
            res = getHttpClient(cloud).execute(httpRequest);
        }
        return res;
    }

    private String getVCloudAuthToken(VCloud vCloud) {
        HttpPost httpRequest = null;
        try {
            httpRequest = new HttpPost(vCloud.getServer() + VCloudDirectorApiConstants.API_SESSION_ENDPOINT);
            httpRequest.addHeader(VCloudDirectorApiConstants.AUTHORIZATION_HEADER, prepareCredentials(vCloud));
            httpRequest.addHeader(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());

            HttpResponse response = getHttpClient(vCloud).execute(httpRequest);
            String result = EntityUtils.toString(response.getEntity());
            checkResponse(response, result);
            return response.getFirstHeader(VCloudDirectorApiConstants.CLOUD_AUTHORIZATION_TOKEN_HEADER).getValue();
        } catch (Exception ex) {
            LOG.error("Failed to execute request: {}", ex.getMessage(), ex);
            return null;
        } finally {
            if (Objects.nonNull(httpRequest)) {
                httpRequest.releaseConnection();
            }
        }
    }

    private boolean isTokenValid(VCloud vCloud, String token) {
        HttpGet httpRequest = null;
        try {
            httpRequest = new HttpGet(vCloud.getServer() + VCloudDirectorApiConstants.API_SESSION_STATE_ENDPOINT);
            httpRequest.addHeader(VCloudDirectorApiConstants.CLOUD_AUTHORIZATION_TOKEN_HEADER, token);
            httpRequest.addHeader(VCloudDirectorApiConstants.ACCEPT_HEADER, vCloud.getApiVersion());

            HttpResponse response = getHttpClient(vCloud).execute(httpRequest);

            return response.getStatusLine().getStatusCode() == 200;
        } catch (Exception ex) {
            LOG.error("Failed to execute request: {}", ex.getMessage(), ex);
            return false;
        } finally {
            if (Objects.nonNull(httpRequest)) {
                httpRequest.releaseConnection();
            }
        }
    }

    private String prepareCredentials(VCloud vCloud) {
        return "Basic " + Base64.getEncoder().encodeToString(String.format("%s:%s", vCloud.getUsername(), vCloud.getPassword()).getBytes());
    }

    private void expireToken(VCloud vCloud, String token) {
        HttpDelete httpRequest = null;
        try {
            httpRequest = new HttpDelete(vCloud.getServer() + VCloudDirectorApiConstants.API_SESSION_ENDPOINT);
            httpRequest.addHeader(VCloudDirectorApiConstants.CLOUD_AUTHORIZATION_TOKEN_HEADER, token);
            getHttpClient(vCloud).execute(httpRequest);
        } catch (Exception ex) {
            LOG.error("Failed to execute request: {}", ex.getMessage(), ex);
            throw new M3SdkException("Error during request execution: " + ex.getMessage(), ex);
        } finally {
            if (Objects.nonNull(httpRequest)) {
                httpRequest.releaseConnection();
            }
        }
    }

    private void checkResponse(HttpResponse response, String result) throws HttpException {
        int statusCode = response.getStatusLine().getStatusCode();
        LOG.debug("Request executed with status code: {}", statusCode);
        LOG.debug("Execution response: {}", result);
        if (statusCode == 409) {
            throw new HttpException("Failed to execute request with code: " + statusCode + ", try to check your configuration.");
        }
        if (statusCode == 503) {
            throw new RemoteServiceUnavailableException("Failed to connect to requested service");
        }
        if (statusCode - 200 > 100) {
            if (result.contains(VCloudDirectorApiConstants.STORAGE_LIMIT_EXCEEDED)) {
                throw new ReadableAgentException("Storage limit exceeded");
            }
            if (result.contains(VCloudDirectorApiConstants.DISK_SIZE_NOT_ENOUGHT)) {
                throw new ReadableAgentException("Requested vm shape does not have enough disk size to run the requested vm");
            }
            if (result.contains(VCloudDirectorApiConstants.PERMISSION_ERROR)) {
                throw new ReadableAgentException("Private agent does not have enough permission to execute the requested action");
            }
            throw new HttpException("Failed to execute request with code: " + statusCode);
        }
    }

    private <T> T executeWithRetry(RetryableOperation<T> operation) {
        Exception lastException = null;
        long totalBackoffMs = 0;

        for (int attempt = 1; attempt <= MAX_RETRY_ATTEMPTS; attempt++) {
            try {
                return operation.execute();
            } catch (ReadableAgentException | RemoteServiceUnavailableException ex) {
                // Don't retry these known exceptions
                throw ex;
            } catch (Exception ex) {
                lastException = ex;

                if (attempt == MAX_RETRY_ATTEMPTS) {
                    LOG.error("Failed to execute request after {} attempts. Total backoff time: {}ms",
                            MAX_RETRY_ATTEMPTS, totalBackoffMs, ex);
                    break;
                }

                // Calculate exponential backoff: 2^(attempt-1) * INITIAL_BACKOFF_MS, capped at MAX_BACKOFF_MS
                long backoffMs = Math.min((long) Math.pow(2, attempt - 1) * INITIAL_BACKOFF_MS, MAX_BACKOFF_MS);
                totalBackoffMs += backoffMs;

                LOG.warn("Request failed on attempt {}/{}. Retrying after {}ms. Error: {}",
                        attempt, MAX_RETRY_ATTEMPTS, backoffMs, ex.getMessage());

                try {
                    Thread.sleep(backoffMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    LOG.error("Retry interrupted", ie);
                    throw new RuntimeException("Retry interrupted", ie);
                }
            }
        }

        // If we get here, all retries failed
        LOG.error("All {} retry attempts failed for request", MAX_RETRY_ATTEMPTS, lastException);
        return null;
    }

    private interface RetryableOperation<T> {
        T execute() throws Exception;
    }

    private HttpClient getHttpClient(VCloud cloud, int timeout) {
        String id = cloud.getId();
        if (id != null) {
            synchronized (httpClientsCache) {
                HttpClient httpClient = httpClientsCache.getIfPresent(id);
                if (httpClient != null) {
                    return httpClient;
                }
                httpClient = new TrackingHttpClientWrapper(getHttpClient(timeout), requestTracker, id);
                httpClientsCache.put(id, httpClient);
                return httpClient;
            }
        } else {
            return new TrackingHttpClientWrapper(getHttpClient(timeout), requestTracker, "admin");
        }
    }

    private HttpClient getHttpClient(VCloud cloud) {
        return getHttpClient(cloud, DEFAULT_TIMEOUT_SEC);
    }

    private CloseableHttpClient getHttpClient(int timeout) {
        RequestConfig.Builder requestBuilder = RequestConfig.custom()
                .setConnectTimeout(timeout * 1000)
                .setSocketTimeout(timeout * 1000)
                .setConnectionRequestTimeout(timeout * 1000);

        PoolingHttpClientConnectionManager connectionManager;
        connectionManager = new PoolingHttpClientConnectionManager(getSocketFactoryRegistry());
        connectionManager.setMaxTotal(100);
        connectionManager.setDefaultMaxPerRoute(2);
        return HttpClientBuilder.create().setConnectionManager(connectionManager).setDefaultRequestConfig(requestBuilder.build()).build();
    }

    private Registry<ConnectionSocketFactory> getSocketFactoryRegistry() {
        try {
            return RegistryBuilder
                    .<ConnectionSocketFactory>create()
                    .register("http", PlainConnectionSocketFactory.getSocketFactory())
                    .register("https", FakeSSLConnectionSocketFactory.getInstance())
                    .build();
        } catch (Exception e) {
            LOG.error("Registry creation failed", e);
            throw new IllegalStateException("Registry creation failed", e);
        }
    }
}
