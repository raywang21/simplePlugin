package org.sample.helloworld;

import clojure.lang.RT;
import clojure.java.api.Clojure;
import clojure.lang.IFn;
import clojure.lang.IPersistentMap;

import org.opensearch.client.node.NodeClient;

import org.opensearch.cluster.metadata.IndexNameExpressionResolver;
import org.opensearch.cluster.node.DiscoveryNodes;
import org.opensearch.common.settings.ClusterSettings;
import org.opensearch.common.settings.IndexScopedSettings;
import org.opensearch.common.settings.Settings;
import org.opensearch.common.settings.SettingsFilter;
import org.opensearch.plugins.ActionPlugin;
import org.opensearch.plugins.Plugin;
import org.opensearch.rest.RestController;
import org.opensearch.rest.RestHandler;

import java.util.List;
import java.util.function.Supplier;

public class HelloWorldPlugin extends Plugin implements ActionPlugin {
    
    static {

        try {
        // 打印当前类（插件主类）的代码来源地址
        System.out.println(">>> Plugin CodeSource URL: " + HelloWorldPlugin.class.getProtectionDomain().getCodeSource().getLocation());
        // 打印 clojure 类的代码来源地址
        System.out.println(">>> RT CodeSource URL: " + RT.class.getProtectionDomain().getCodeSource().getLocation());
        } catch (Exception e) {
            e.printStackTrace();
        }

        //startNRepl();
    }

    private static void startNRepl() {
        // --- 关键修复 1：TCCL 设置 ---
        ClassLoader originalTccl = Thread.currentThread().getContextClassLoader();
        ClassLoader pluginClassLoader = HelloWorldPlugin.class.getClassLoader();

        try {
            Thread.currentThread().setContextClassLoader(pluginClassLoader);

            System.out.println("--- Starting Clojure nREPL Server ---");
            //Clojre.var 定义函数，对定义好的函数调用invoke，并传递相应参数进入，是执行它
            IFn require = Clojure.var("clojure.core", "require");
            require.invoke(Clojure.read("nrepl.server"));
            require.invoke(Clojure.read("cider.nrepl"));   
            
            IFn start = Clojure.var("nrepl.server", "start-server");
            IFn ciderHandler = Clojure.var("cider.nrepl", "cider-nrepl-handler");
            int port = 7888;
            //start.invoke(Clojure.read(":port"), Clojure.read(Integer.toString(port)), Clojure.read(":handler"), ciderHandler );
            start.invoke(
                Clojure.read(":port"), Clojure.read(Integer.toString(port)),   
                Clojure.read(":bind"), "0.0.0.0",  // <-- 增加这一行，允许从外部（Docker）连接
                Clojure.read(":handler"), ciderHandler 
            );
            System.out.println("nrepl server started on port " + port);

        } catch (Exception e) {
            System.err.println("Error starting nREPL: " + e.getMessage());
            e.printStackTrace();
        } finally {
            // 还原 TCCL
            Thread.currentThread().setContextClassLoader(originalTccl);
        }
    }

    // 【关键】定义静态变量
    // 使用 volatile 保证多线程可见性（防止 nREPL 线程读到 null）
    public static volatile NodeClient client = null;

    // 提供静态的 Getter，方便 Clojure 调用
    public static NodeClient getClient() {
        return client;
    }

    // 提供静态的 Setter
    public static void setClient(NodeClient nodeClient) {
        HelloWorldPlugin.client = nodeClient;
    }

    @Override
    public List<RestHandler> getRestHandlers(Settings settings,
                                           RestController restController,
                                           ClusterSettings clusterSettings,
                                           IndexScopedSettings indexScopedSettings,
                                           SettingsFilter settingsFilter,
                                           IndexNameExpressionResolver indexNameExpressionResolver,
                                           Supplier<DiscoveryNodes> nodesInCluster) {
        return List.of(new HelloWorldRestHandler());
    }
}
