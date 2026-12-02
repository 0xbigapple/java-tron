package org.tron.core.jsonrpc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.googlecode.jsonrpc4j.JsonRpcServer;
import com.googlecode.jsonrpc4j.ProxyUtil;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Assert;
import org.tron.core.services.jsonrpc.JsonRpcErrorResolver;
import org.tron.core.services.jsonrpc.TronJsonRpc;
import org.tron.json.JSON;
import org.tron.json.JSONObject;

final class JsonRpcTestSupport {

  private JsonRpcTestSupport() {
  }

  static JsonRpcServer newJsonRpcServer(TronJsonRpc tronJsonRpc) {
    ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
    Object compositeService = ProxyUtil.createCompositeServiceProxy(
        classLoader,
        new Object[] {tronJsonRpc},
        new Class[] {TronJsonRpc.class},
        true);
    JsonRpcServer server = new JsonRpcServer(compositeService);
    server.setErrorResolver(JsonRpcErrorResolver.INSTANCE);
    server.setShouldLogInvocationErrors(false);
    return server;
  }

  static JSONObject handleJsonRpc(JsonRpcServer server, String method, JsonArray params)
      throws Exception {
    JsonObject request = new JsonObject();
    request.addProperty("jsonrpc", "2.0");
    request.addProperty("method", method);
    request.add("params", params);
    request.addProperty("id", 1);

    ByteArrayOutputStream output = new ByteArrayOutputStream();
    server.handleRequest(
        new ByteArrayInputStream(request.toString().getBytes(StandardCharsets.UTF_8)), output);
    String responseBody = output.toString("UTF-8");

    Assert.assertFalse(responseBody, responseBody.contains("java."));
    Assert.assertFalse(responseBody, responseBody.contains("NullPointerException"));
    JSONObject response = JSON.parseObject(responseBody);
    Assert.assertEquals("2.0", response.getString("jsonrpc"));
    Assert.assertEquals(1, response.getIntValue("id"));
    return response;
  }

  static JsonArray jsonParams(Object... values) {
    JsonArray params = new JsonArray();
    for (Object value : values) {
      if (value == null) {
        params.add(JsonNull.INSTANCE);
      } else if (value instanceof JsonElement) {
        params.add((JsonElement) value);
      } else if (value instanceof String) {
        params.add((String) value);
      } else if (value instanceof Boolean) {
        params.add((Boolean) value);
      } else if (value instanceof Number) {
        params.add((Number) value);
      } else {
        throw new IllegalArgumentException("unsupported JSON parameter type: " + value.getClass());
      }
    }
    return params;
  }
}
