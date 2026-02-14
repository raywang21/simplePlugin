package org.sample.helloworld;

import java.security.AccessController;
import java.security.PrivilegedAction;
import java.security.PrivilegedExceptionAction;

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

    // 静态变量：保存加载后的 Var，全局共享
    // 定义两个静态 Var，分别对应两个 Endpoint
    private static Var fnHelloWorld;
    private static Var fnHelloWorld1;

    static {
        //fnHelloWorld = loadClojureScriptInProd("helloworldhandler", "process-request");
        //fnHelloWorld1 = loadClojureScriptInProd("helloworldhandler", "process-request-1");
    }

    private static Var loadClojureScriptInProd(String namespace, String functionName) {
        // 显式强制转换为 PrivilegedAction<Var>，消除歧义
        return AccessController.doPrivileged((PrivilegedAction<Var>) () -> {
            
            ClassLoader originalTccl = Thread.currentThread().getContextClassLoader();
            ClassLoader pluginClassLoader = HelloWorldRestHandler.class.getClassLoader();

            try {
                System.out.println("--- Loading " + namespace + " : " + functionName + " ---");
                
                // 1. 设置环境
                Thread.currentThread().setContextClassLoader(pluginClassLoader);

                // 2. 使用 RT.load 加载
                System.out.println("Loading Clojure script from: ");
                System.out.println(System.getProperty("java.class.path"));
                
                RT.load(namespace);
                System.out.println("--- Clojure Script Loaded Successfully ---");
                
                // 3. 获取 Var
                return RT.var(namespace, functionName);

            } catch (Exception e) {
                System.err.println("Failed to load Clojure script: " + namespace);
                e.printStackTrace();
                return null; // 加载失败返回 null
            } finally {
                // 4. 恢复环境
                Thread.currentThread().setContextClassLoader(originalTccl);
            }
        });
    }

    @Override
    public String getName() {
        return "clojure_integration_action";
    }

    @Override
    public List<Route> routes() {
        return List.of(
            new Route(GET, "/_plugins/helloworld"),
            new Route(GET, "/_plugins/helloworld1") // 新增路由
        );
    }

    /**
    * 开发模式：从文件系统加载脚本
    * 
    * @param scriptPath   脚本文件的绝对路径 (例如 /usr/share/opensearch/plugins/helloworld/helloworldhandler.clj)
    * @param namespace    命名空间 (通常与文件名一致，例如 "helloworldhandler")
    * @param functionName  要调用的函数名 (例如 "process-request")
    * @return Clojure 的 Var 对象
    * @throws Exception 加载失败抛出异常
    */
    private Var loadClojureScriptInDev(String scriptPath, String namespace, String functionName) throws Exception {
        // 使用 doPrivileged 包裹所有需要特权的操作
        // 使用 PrivilegedExceptionAction<Var> 允许抛出异常并返回 Var 对象
        return AccessController.doPrivileged((PrivilegedExceptionAction<Var>) () -> {
            
            // 1. 在函数内部获取当前的类加载器
            ClassLoader originalTccl = Thread.currentThread().getContextClassLoader();
            ClassLoader pluginClassLoader = HelloWorldRestHandler.class.getClassLoader();

            try {
                // 2. 设置环境：将 TCCL 切换为插件类加载器
                Thread.currentThread().setContextClassLoader(pluginClassLoader);

                // 3. 打印调试信息
                System.out.println("Loading Clojure script from file: " + scriptPath);
                System.out.println("Working Directory: " + System.getProperty("user.dir"));

                // 4. 加载脚本 (使用 load-file 加载磁盘上的文件)
                RT.var("clojure.core", "load-file").invoke(scriptPath);

                // 5. 获取并返回函数 Var (使用传入的 namespace 和 functionName)
                // 这里直接 return Var 对象，与外层的 <Var> 泛型匹配
                return RT.var(namespace, functionName);

            } finally {
                // 6. 恢复环境：无论成功或失败，都还原 TCCL
                Thread.currentThread().setContextClassLoader(originalTccl);
            }
        });
    }

    @Override
    protected RestChannelConsumer prepareRequest(RestRequest request, NodeClient client) throws IOException {
        
        // 1. 准备 Java 业务参数
        Map<String, String> params = new HashMap<>();
        request.params().forEach((k, v) -> params.put(k, v));

        HelloWorldPlugin.setClient(client);
        GenericSearchWrapper searchWrapper = new GenericSearchWrapper(client);

        try {

            String SCRIPT_PATH = "/usr/share/opensearch/plugins/helloworld/helloworldhandler.clj";
            String SCRIPT_PATH1 = "/usr/share/opensearch/plugins/helloworld/helloworldhandler1.clj";
            // 调用load-file方法加载脚本，直接获得 Var 对象，热更新
            fnHelloWorld = loadClojureScriptInDev(SCRIPT_PATH, "helloworldhandler", "process-request");
            fnHelloWorld1 = loadClojureScriptInDev(SCRIPT_PATH1, "helloworldhandler1", "process-request");

            // 根据 URL 路径选择使用哪个 Var
            String path = request.path();
            // 1. 声明为 final，并使用 if-else 确保只赋值一次
            final Var fn;

            // 2. 逻辑判断：先匹配具体的路径，避免 "helloworld" 也匹配到 "helloworld1"
            if (path.contains("/helloworld1")) {
                fn = fnHelloWorld1;
            } else {
                fn = fnHelloWorld; // 默认或 /helloworld
            }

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