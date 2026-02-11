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

    // 静态变量：保存加载后的 Var，全局共享
    private static Var fn = null;

    static {
        fn = loadClojureScriptInProd("helloworldhandler");
    }

    private static Var loadClojureScriptInProd(String scriptPath) {

        ClassLoader originalTccl = Thread.currentThread().getContextClassLoader();
        ClassLoader pluginClassLoader = HelloWorldRestHandler.class.getClassLoader();

        try {
            System.out.println("--- Initializing Clojure Script from Classpath ---");
            
            // 1. 设置环境
            Thread.currentThread().setContextClassLoader(pluginClassLoader);

            // 2. 使用 RT.load 加载 (从 Classpath/resources)
            // 注意：这里不需要 .clj 后缀，也不需要路径分隔符
            // 假设文件在 resources/helloworldhandler.clj
            System.out.println("Loading Clojure script from: ");
            System.out.println(System.getProperty("java.class.path"));
            RT.load(scriptPath);
            System.out.println("--- Clojure Script Loaded Successfully ---");
            // 3. 获取 Var
            return RT.var("helloworldhandler", "process-request");

        } catch (Exception e) {
            System.err.println("Failed to load Clojure script: " + scriptPath);
            e.printStackTrace();
            return null; // 加载失败返回 null，调用时需要检查
        } finally {
            // 4. 恢复环境
            Thread.currentThread().setContextClassLoader(originalTccl);
        }
    }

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
    private static Var loadClojureScriptInDev(String scriptPath) throws Exception {
        // 1. 在函数内部获取当前的类加载器
        ClassLoader originalTccl = Thread.currentThread().getContextClassLoader();
        ClassLoader pluginClassLoader = HelloWorldRestHandler.class.getClassLoader();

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
            // 调用load-file方法加载脚本，直接获得 Var 对象，热更新
            // fn = loadClojureScriptInDev(SCRIPT_PATH);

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
                if (fn != null) {
                    try {
                        fn.invoke(searchWrapper, params, callback);
                    } catch (Exception e) {
                        try {
                            callback.onError(e);
                        } catch (Exception ex) { /* ignore */ }
                    }
                }
                else {
                    String errorMsg = "Clojure function Var is null. Check if the script loaded correctly.";
                    System.out.println(errorMsg);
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