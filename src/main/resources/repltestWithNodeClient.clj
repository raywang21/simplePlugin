(comment
  ;; 设置编译路径，生成的 .class 文件会放在 plugins/helloworld 目录下
  (set! *compile-path* "plugins/helloworld")
  ;; (set! *source-path* "src/main/resources")
  ;; 编译 Clojure 脚本，生成 .class 文件，以便RT.load能加载
  (compile 'helloworldhandler)  

)
;; 导入类
(import 'org.sample.helloworld.HelloWorldPlugin)

(import 'org.opensearch.action.search.SearchRequest)
(import 'org.opensearch.search.builder.SearchSourceBuilder)
(import 'org.opensearch.index.query.QueryBuilders)

(import 'org.opensearch.core.action.ActionListener)
(import 'java.util.concurrent.CountDownLatch)

;; 获取 client
(def my-client (HelloWorldPlugin/getClient))

(defn build-search-request [index-name size]
  (println "Building request for index:" index-name)
  (doto (SearchRequest.)
    ;; 对应 Java: searchRequest.indices(indices.toArray(new String[0]));
    ;; 因为 index-name 是一个字符串，我们先把它包进 vector [index-name]
    ;; 然后用 into-array 将其转为 String 数组
    (.indices (into-array String [index-name]))

    (.source (doto (SearchSourceBuilder.)
               (.query (QueryBuilders/matchAllQuery))
               (.size size)))))

(defn execute-search [client request]
  (let [latch (CountDownLatch. 1)
        result-atom (atom nil)]

    (println "Sending search request...")

    (.search client request
             (reify ActionListener
               (onResponse [this response]
                 (println "Received response!")
                 (reset! result-atom response)
                 (.countDown latch))

               (onFailure [this e]
                 (println "Search failed with error:" (.getMessage e))
                 (.countDown latch))))

    ;; 等待结果
    (println "Waiting for response...")
    (.await latch 5 java.util.concurrent.TimeUnit/SECONDS)

    @result-atom))

(comment
  ;; 现在你可以在 REPL 中使用 my-client 进行测试了  
  my-client

  ;; 1. 构建请求
  (def my-req (build-search-request "opensearch_dashboards_sample_data_logs" 10))

  ;; 2. 执行搜索
  (def my-response (execute-search my-client my-req))

  ;; 3. 查看结果
  (if my-response
    (println "Success! Total hits:"  (.toString my-response))
    (println "Failed to get response."))

  ;; 4. 查看整个 JSON 结果
  (.toString my-response)

  ;; 5. 获取命中的文档列表
  (def hits (.getHits my-response))
  (.getHits hits)

  ;; 6. 遍历打印每个文档的 source (JSON 格式)
  (doseq [hit (.getHits hits)]
    (println (.getSourceAsString hit)))

  ;; 查看系统属性，确认 Java 和 OpenSearch 的环境
  (require '[clojure.pprint :refer [pprint]])
  (pprint (System/getProperties))

  (def sys-props (into {} (System/getProperties)))
  (keys sys-props)

  (sys-props "java.home")
  (sys-props "opensearch.home")

  (doseq [k (keys (into {} (System/getProperties)))]
    (when (clojure.string/includes? (str k) "opensearch")
      (println (str k "=" (System/getProperty k)))))

  )

