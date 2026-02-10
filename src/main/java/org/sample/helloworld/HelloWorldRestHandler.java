package org.sample.helloworld;

import clojure.lang.RT;
import org.opensearch.client.node.NodeClient;
import org.opensearch.rest.BaseRestHandler;
import org.opensearch.rest.RestChannel;
import org.opensearch.core.rest.RestStatus;
import org.opensearch.rest.RestRequest;
import org.opensearch.rest.BytesRestResponse;

import static org.opensearch.rest.RestRequest.Method.GET;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.List;

public class HelloWorldRestHandler extends BaseRestHandler {

    private static final String SCRIPT_PATH = "/usr/share/opensearch/plugins/helloworld/helloworldhandler.clj";

    @Override
    public String getName() {
        return "clojure_integration_action";
    }

    @Override
    public List<Route> routes() {
        return List.of(new Route(GET, "/_plugins/helloworld"));
    }

    @Override
    protected RestChannelConsumer prepareRequest(RestRequest request, NodeClient client) throws IOException {
        
        ClassLoader originalTccl = Thread.currentThread().getContextClassLoader();
        ClassLoader pluginClassLoader = this.getClass().getClassLoader();

        try {

            // 【关键】每次请求进来时，更新静态 client
            // 虽然 OpenSearch 通常只有一个 NodeClient，但这样写最保险
            HelloWorldPlugin.setClient(client);

            // 1. 设置类加载器
            Thread.currentThread().setContextClassLoader(pluginClassLoader);

            // 2. 准备参数
            Map<String, String> params = new HashMap<>();
            request.params().forEach((k, v) -> params.put(k, v));

            // 3. 创建 Wrapper
            GenericSearchWrapper searchWrapper = new GenericSearchWrapper(client);

            // 4. 加载脚本
            RT.var("clojure.core", "load-file").invoke(SCRIPT_PATH);

            // 5. 返回 RestChannelConsumer
            return channel -> {
                
                // 6. 【关键改进】在 RestChannelConsumer 内部创建回调实例
                // 这个回调负责将结果写回 HTTP 响应
                ResultCallback callback = new ResultCallback() {
                    @Override
                    public void onSuccess(String json) {
                        try {
                            channel.sendResponse(new BytesRestResponse(RestStatus.OK, "application/json", json));
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }

                    @Override
                    public void onError(Exception e) {
                        try {
                            channel.sendResponse(new BytesRestResponse(RestStatus.INTERNAL_SERVER_ERROR, "application/json", "{\"error\": \"" + e.getMessage() + "\"}"));
                        } catch (Exception ioException) {
                            ioException.printStackTrace();
                        }
                    }
                };

                // 7. 将 callback 传给 Clojure
                // 执行到这里时，方法立即返回，线程被释放。
                // 只有当 OpenSearch 搜索完成（通过回调）时，才会触发 channel.sendResponse
                try {
                    RT.var("helloworldhandler", "process-request").invoke(searchWrapper, params, callback);
                } catch (Exception e) {
                    // 如果 Clojure 调用本身失败（比如脚本语法错），立即报错
                    try {
                        callback.onError(e);
                    } catch (Exception ex) { /* ignore */ }
                }
            };

        } catch (Exception e) {
            e.printStackTrace();
            return channel -> {
                try {
                    channel.sendResponse(new BytesRestResponse(RestStatus.INTERNAL_SERVER_ERROR, "Init Error: " + e.getMessage()));
                } catch (Exception e1) { /* ignore */ }
            };
        } finally {
            Thread.currentThread().setContextClassLoader(originalTccl);
        }
    }
}