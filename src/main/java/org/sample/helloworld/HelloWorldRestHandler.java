package org.sample.helloworld;

import clojure.lang.RT;
import clojure.lang.Var;
import java.io.IOException;

import org.opensearch.client.node.NodeClient;
import org.opensearch.rest.BaseRestHandler;
import org.opensearch.rest.BytesRestResponse;
import org.opensearch.rest.RestRequest;
import org.opensearch.core.rest.RestStatus;

import java.util.List;
import java.nio.charset.StandardCharsets;

import static org.opensearch.rest.RestRequest.Method.GET;

public class HelloWorldRestHandler extends BaseRestHandler {

    @Override
    public String getName() {
        return "helloworld_rest_handler";
    }

    @Override
    public List<Route> routes() {
        return List.of(new Route(GET, "/_plugins/helloworld"));
    }

   @Override
    protected RestChannelConsumer prepareRequest(RestRequest request, NodeClient client) throws IOException {
        // --- 调试代码开始，显示插件寻找依赖的路径 ---
        ClassLoader loader = getClass().getClassLoader();
        System.out.println("--------------------------------------------------------");
        System.out.println("Plugin ClassLoader Debug Info:");
        System.out.println("Loader Class: " + loader.getClass().getName());
        
        // OpenSearch 的 PluginClassLoader 继承自 URLClassLoader
        if (loader instanceof java.net.URLClassLoader) {
            java.net.URL[] urls = ((java.net.URLClassLoader) loader).getURLs();
            System.out.println("Total Classpath Entries: " + urls.length);
            for (java.net.URL url : urls) {
                System.out.println(" -> " + url);
            }
        } else {
            System.out.println("Loader is not URLClassLoader (Unexpected)");
        }
        System.out.println("--------------------------------------------------------");
        // --- 调试代码结束 ---

        // 安全的写法：临时设置 + 强制还原
        ClassLoader originalTccl = Thread.currentThread().getContextClassLoader();
        ClassLoader pluginClassLoader = this.getClass().getClassLoader(); // 插件类加载器

        try {
            Thread.currentThread().setContextClassLoader(pluginClassLoader);
            // --- 开发模式核心 ---
            // 每次请求都从磁盘绝对路径强制加载
            RT.var("clojure.core", "load-file").invoke("/usr/share/opensearch/plugins/helloworld/helloworldhandler.clj");

            // 获取并调用函数
            return (RestChannelConsumer) RT.var("hellworldhandler", "create-handler").invoke(client);

        } catch (Exception e) {
            e.printStackTrace(); // 开发阶段直接打印堆栈方便找 Bug
            
            // --- 修正的重点在这里 ---
            // 返回一个 RestChannelConsumer
            return channel -> {
                // 【关键】try-catch 必须写在 Lambda 表达式内部
                // 因为 sendResponse 会抛出 IOException，而 RestChannelConsumer 接口没有声明 throws
                try {
                    channel.sendResponse(new BytesRestResponse(RestStatus.INTERNAL_SERVER_ERROR, "Dev Error: " + e.getMessage()));
                } catch (Exception ioException) {
                    // ignore
                }
            };
        }
        finally {
            // 无论是否异常，都必须还原原始 TCCL
            Thread.currentThread().setContextClassLoader(originalTccl);
        }
    }
}
