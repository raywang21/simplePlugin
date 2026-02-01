
# 编译插件
./gradlew clean build

# 拷贝windows下的文件到wsl2中的docker：
## 在wsl2中执行
docker cp /mnt/d/RayWang250717/JavaProjects/BackEnd/simplePlugin/build/distributions/simplePlugin-1.0.zip opensearch2.19.4:/usr/share/opensearch/
注意：Windows 路径中的反斜杠 \ 要换成正斜杠 /，且去掉盘符后的冒号（C:\ → /mnt/c/）。
## 进入docker中验证
docker exec -it opensearch2.19.4 bash

docker exec -it opensearch2.19.4 ls /usr/share/opensearch/

## 安装插件
bin/opensearch-plugin install file:///usr/share/opensearch/simplePlugin-1.0.zip

## 重启opensearch
docker stop opensearch2.19.4
docker start opensearch2.19.4
docker logs opensearch2.19.4


## 卸载插件：
bin/opensearch-plugin remove helloworld


## 便捷更新插件程序
docker cp /mnt/d/RayWang250717/JavaProjects/BackEnd/simplePlugin/src/main/resources/helloworldhandler.clj opensearch2.19.4:/usr/share/opensearch/plugins/helloworld

docker cp /mnt/d/RayWang250717/JavaProjects/BackEnd/simplePlugin/build/libs/simplePlugin-1.0.jar opensearch2.19.4:/usr/share/opensearch/plugins/helloworld

## 修改opensearch.yml
在/usr/share/opensearch/config下面


## 访问插件
GET /_plugins/helloworld

测试证明 _plugins/helloworld改为_plugins/hello是可以的，也就是说endpoint名称与类名可以不同。


# 后端插件密码机制如何处理？
opensearch.SearchRequest类，searchSourceBuilder，searchResponse。
跨插件调用，InternalClientUitl来做。

当你在开发 OpenSearch 插件时，不要像外部应用那样使用 OpenSearchClient 或 RestHighLevelClient（通过 HTTP 请求）。
因为你的插件代码是运行在 OpenSearch 节点内部的同一个 JVM 里，你应该直接使用内部客户端。
主要有两种方式来实现插件访问 OpenSearch：
1. 使用 NodeClient (最常用)
这是插件中最标准的访问方式。NodeClient 允许你直接调用 OpenSearch 的内部 Action，而无需经过网络层（HTTP），效率最高。
场景 A：在自定义 REST API 插件中
如果你在写一个 BaseRestHandler，prepareRequest 方法会直接传入 NodeClient 参数。
java
public class MyCustomRestAction extends BaseRestHandler {

    @Override
    protected RestChannelConsumer prepareRequest(RestRequest request, NodeClient client) throws IOException {
        // 直接使用传入的 client
        
        // 1. 构建一个 SearchRequest
        SearchRequest searchRequest = new SearchRequest("my-index");
        SearchSourceBuilder sourceBuilder = new SearchSourceBuilder();
        sourceBuilder.query(QueryBuilders.matchAllQuery());
        searchRequest.source(sourceBuilder);

        // 2. 返回一个 Consumer，处理响应
        return channel -> client.search(searchRequest, new ActionListener<SearchResponse>() {
            @Override
            public void onResponse(SearchResponse response) {
                try {
                    // 成功：将结果转换为 JSON 返回给 HTTP 请求者
                    channel.sendResponse(new BytesRestResponse(RestStatus.OK, response.toString()));
                } catch (Exception e) {
                    onFailure(e);
                }
            }

            @Override
            public void onFailure(Exception e) {
                // 失败处理
                try {
                    channel.sendResponse(new BytesRestResponse(RestStatus.INTERNAL_SERVER_ERROR, e.getMessage()));
                } catch (IOException ioException) {
                    // ignore
                }
            }
        });
    }
    
    // ... routes() 和 getName() 方法
}

# 关键注意事项：不要阻塞线程！
这是插件开发中最容易踩的坑。
- Netty 事件循环线程：当 NodeClient 执行操作时，它会在网络层线程中运行。
- 禁止：在这些回调或网络线程中调用 .actionGet()（阻塞等待结果）。这会卡死整个节点的网络请求处理，导致 OpenSearch 假死。
- 正确做法：始终使用 ActionListener 异步回调，或者在单独的线程池中运行阻塞代码。

# 关于Gradle：
检查项目根目录下的
gradle\wrapper\gradle-wrapper.properties文件
对于里面这行，确认它是指向华为云，而非国外的地址
distributionUrl=https\://mirrors.huaweicloud.com/gradle/gradle-8.10-all.zip
这行只是为了校验，从不同链接下载的文件，sha256应该是一样的，不必特别care
distributionSha256Sum=682b4df7fe5accdca84a4d1ef6a3a6ab096b3efd5edf7de2bd8c758d95a93703
然后在项目根目录下运行
## ./gradlew clean build
它就会下载和调用正确的gradle版本，并使用现有的java版本，编译成功。
gradle安装包缺省下载到这里：
用户目录下\.gradle\wrapper\dists

opensearch启动参数：
[2026-01-31T15:01:35,587][INFO ][o.o.n.Node               ] [48234f9451dd] JVM arguments [-Xshare:auto, -Dopensearch.networkaddress.cache.ttl=60, -Dopensearch.networkaddress.cache.negative.ttl=10, -XX:+AlwaysPreTouch, -Xss1m, -Djava.awt.headless=true, -Dfile.encoding=UTF-8, -Djna.nosys=true, -XX:-OmitStackTraceInFastThrow, -XX:+ShowCodeDetailsInExceptionMessages, -Dio.netty.noUnsafe=true, -Dio.netty.noKeySetOptimization=true, -Dio.netty.recycler.maxCapacityPerThread=0, -Dio.netty.allocator.numDirectArenas=0, -Dlog4j.shutdownHookEnabled=false, -Dlog4j2.disable.jmx=true, -Djava.security.manager=allow, -Djava.locale.providers=SPI,COMPAT, -Xms1g, -Xmx1g, -XX:+UseG1GC, -XX:G1ReservePercent=25, -XX:InitiatingHeapOccupancyPercent=30, -Djava.io.tmpdir=/tmp/opensearch-7317897997021414753, -XX:+HeapDumpOnOutOfMemoryError, -XX:HeapDumpPath=data, -XX:ErrorFile=logs/hs_err_pid%p.log, -Xlog:gc*,gc+age=trace,safepoint:file=logs/gc.log:utctime,pid,tags:filecount=32,filesize=64m, -Djava.security.manager=allow, --add-modules=jdk.incubator.vector, -Djava.util.concurrent.ForkJoinPool.common.threadFactory=org.opensearch.secure_sm.SecuredForkJoinWorkerThreadFactory, -Dclk.tck=100, -Djdk.attach.allowAttachSelf=true, -Djava.security.policy=/usr/share/opensearch/config/opensearch-performance-analyzer/opensearch_security.policy, --add-opens=jdk.attach/sun.tools.attach=ALL-UNNAMED, -Dopensearch.cgroups.hierarchy.override=/, -XX:MaxDirectMemorySize=536870912, -Dopensearch.path.home=/usr/share/opensearch, -Dopensearch.path.conf=/usr/share/opensearch/config, -Dopensearch.distribution.type=tar, -Dopensearch.bundled_jdk=true]

-Djava.security.manager=allow
-Djava.security.policy=/usr/share/opensearch/config/opensearch-performance-analyzer/opensearch_security.policy

# 实践证明opensearch插件的依赖路径是插件根目录，而不是libs目录。
无论对于2.17.0，还是对于2.19.4。

# plugin-security.policy中一般会给予最大权限
以下来自 asset-management插件，供参考
grant {
  permission java.net.SocketPermission "*:*", "connect,resolve";
  permission java.lang.RuntimePermission "getClassLoader";
  permission java.lang.RuntimePermission "createClassLoader";
  permission java.lang.RuntimePermission "setContextClassLoader";
  permission java.lang.RuntimePermission "closeClassLoader";
  permission java.lang.RuntimePermission "accessDeclaredMembers";
  permission java.lang.reflect.ReflectPermission "suppressAccessChecks";
  permission java.lang.RuntimePermission "defineClass";
  permission java.io.FilePermission "<<ALL FILES>>", "read,write,delete,execute";
  permission java.lang.RuntimePermission "accessClassInPackage.com.sun.jndi.ldap"; 
};

