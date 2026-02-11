package org.sample.helloworld;

import clojure.lang.RT;
import clojure.lang.Var;
import org.opensearch.client.node.NodeClient;
import org.opensearch.rest.BaseRestHandler;
import org.opensearch.rest.RestChannel;
import org.opensearch.rest.RestRequest;
import org.opensearch.rest.BytesRestResponse;
import org.opensearch.core.rest.RestStatus;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.opensearch.rest.RestRequest.Method.GET;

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

    /**
     * 私有方法：加载 Clojure 脚本
     * 
     * @param scriptPath 脚本路径
     * @return Clojure 的 Var 对象
     * @throws Exception 加载失败抛出异常
     */
    private Var loadClojureScript(String scriptPath) throws Exception {
        // 1. 在函数内部获取当前的类加载器
        ClassLoader originalTccl = Thread.currentThread().getContextClassLoader();
        ClassLoader pluginClassLoader = this.getClass().getClassLoader();

        try {
            // 2. 设置环境：将 TCCL 切换为插件类加载器
            Thread.currentThread().setContextClassLoader(pluginClassLoader);

            // 3. 加载脚本
            System.out.println("Loading Clojure script from: ");
            System.out.println(System.getProperty("user.dir"));
            RT.var("clojure.core", "load-file").invoke(scriptPath);

            // 4. 获取并返回函数 Var
            return RT.var("helloworldhandler", "process-request");

        } finally {
            // 5. 恢复环境：无论成功或失败，都还原 TCCL
            Thread.currentThread().setContextClassLoader(originalTccl);
        }
    }

    @Override
    protected RestChannelConsumer prepareRequest(RestRequest request, NodeClient client) throws IOException {
        
        // 1. 准备 Java 业务参数
        Map<String, String> params = new HashMap<>();
        request.params().forEach((k, v) -> params.put(k, v));

        HelloWorldPlugin.setClient(client);
        GenericSearchWrapper searchWrapper = new GenericSearchWrapper(client);

        try {
            // 2. 【核心改动】调用私有方法加载脚本，直接获得 Var 对象
            // 内部自动处理了环境准备（TCCL切换）和恢复
            Var fn = loadClojureScript(SCRIPT_PATH);

            // 3. 返回 RestChannelConsumer，直接对 fn 进行 invoke
            return channel -> {
                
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

                // 【极简调用】直接 invoke，加载时的环境管理已经在上面的函数里完成了
                try {
                    fn.invoke(searchWrapper, params, callback);
                } catch (Exception e) {
                    try {
                        callback.onError(e);
                    } catch (Exception ex) { /* ignore */ }
                }
            };

        } catch (Exception e) {
            e.printStackTrace();
            return channel -> {
                try {
                    channel.sendResponse(new BytesRestResponse(RestStatus.INTERNAL_SERVER_ERROR, "application/json", "{\"error\": \"Failed to load Clojure script: " + e.getMessage() + "\"}"));
                } catch (Exception e1) { /* ignore */ }
            };
        }
    }

    
}