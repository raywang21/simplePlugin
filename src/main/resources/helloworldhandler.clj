;; 文件路径: /tmp/opensearch_handler.clj

(ns helloworldhandler
  ;; 引入 OpenSearch 相关的 Java 类
  (:import [org.opensearch.action.search SearchRequest]
           [org.opensearch.client NodeClient]
           [org.opensearch.rest RestChannel RestChannelConsumer RestStatus BytesRestResponse]
           [org.opensearch.action ActionListener]
           [org.opensearch.search.builder SearchSourceBuilder]
           [org.opensearch.index.query QueryBuilders]
           [java.io IOException]))

;; 定义处理函数，只接收 NodeClient
;; SearchRequest 在这里构建
(defn create-handler [^NodeClient client]
  
  ;; 1. 在 Clojure 内部构建 SearchRequest
  (let [;; 你可以在这里写死索引名，或者从配置中读取
        index-name "movies" 
        search-request (doto (SearchRequest. index-name)
                         ;; 设置查询条件：matchAll
                         (.source (doto (SearchSourceBuilder.)
                                    (.query (QueryBuilders/matchAllQuery)))))]
    
    ;; 2. 返回 RestChannelConsumer
    (reify RestChannelConsumer
      (accept [this channel]
        ;; 执行搜索
        (.search client search-request
                 ;; 3. 定义异步监听器
                 (reify ActionListener
                   (onResponse [this response]
                     (try
                       ;; 成功逻辑
                       (.sendResponse channel (BytesRestResponse. RestStatus/OK (.toString response)))
                       (catch Exception e
                         (.onFailure this e))))
                   
                   (onFailure [this e]
                     ;; 失败逻辑
                     (try
                       (.sendResponse channel (BytesRestResponse. RestStatus/INTERNAL_SERVER_ERROR (.getMessage e)))
                       (catch IOException ioException
                         ;; ignore
                         )))))))))