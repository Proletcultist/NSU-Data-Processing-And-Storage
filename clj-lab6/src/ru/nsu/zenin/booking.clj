(ns ru.nsu.zenin.booking
  (:require [clojure.data.priority-map :refer [priority-map]]))

;;;an empty route map
;;;it is enough to use either forward or backward part (they correspond to each other including shared reference to number of tickets)
;;;:forward is a map with route start point names as keys and nested map as values
;;;each nested map has route end point names as keys and route descriptor as values
;;;each route descriptor is a map (structure in fact) of the fixed structure where 
;;;:price contains ticket price
;;;and :tickets contains reference to tickets number
;;;:backward has the same structure but start and end points are reverted 
(def empty-map
  {:forward {},
   :backward {}})

(defn route
  "Add a new route (route) to the given route map
   route-map - route map to modify
   from - name (string) of the start point of the route
   to - name (string) of the end poiunt of the route
   price - ticket price
   tickets-num - number of tickets available"
  [route-map from to price tickets-num]
  (let [tickets (ref tickets-num :validator (fn [state] (>= state 0))),     ;reference for the number of tickets 
        orig-source-desc (or (get-in route-map [:forward from]) {}),
        orig-reverse-dest-desc (or (get-in route-map [:backward to]) {}),
        route-desc {:price price,                                            ;route descriptor
                   :tickets tickets},
        source-desc (assoc orig-source-desc to route-desc),
        reverse-dest-desc (assoc orig-reverse-dest-desc from route-desc)]
    (-> route-map
      (assoc-in [:forward from] source-desc)
      (assoc-in [:backward to] reverse-dest-desc))))

(defn dijkstra
  "Find the shortest routes from one node to all others
   route-map - route map in which routes will be searched
   from - name (string) of the start point of the routes
   Returns a map with point names as keys and destination descriptors as values
   Each destination descriptor is a structure where
   :price contains the route price
   :pred contains a predcestor of the point"
  [route-map from]
  (loop [nodes-queue (priority-map from 0)
         results {from {:price 0, :pred nil}}]
    (if (empty? nodes-queue)
      results
      (let [[head head-price] (peek nodes-queue)
            relaxed (->> (get-in route-map [:forward head])
                         (filter (fn [[to to-desc]] (pos? @(:tickets to-desc))))
                         (map (fn [[to to-desc]] [to (:price to-desc)]))
                         (filter (fn [[to to-price]]
                                   (or (not (contains? results to))
                                       (< (+ head-price to-price) 
                                          (get-in results [to :price])))))
                         (map (fn [[to to-price]] 
                                [to (+ head-price to-price)])))]
        (recur (reduce 
                 (fn [nodes-queue [to to-price]] (assoc nodes-queue to to-price))
                 (pop nodes-queue)
                 relaxed)
               (reduce
                 (fn [results [to to-price]] (assoc results to {:price to-price, :pred head}))
                 results
                 relaxed))))))

(defn restore-path
  [dijkstra-res to]
  (loop [current to
         path '()]
    (if (nil? current)
      path
      (recur (get-in dijkstra-res [current :pred]) (conj path current)))))

(def transaction-tries (atom 0))

(defn book-tickets
  "Tries to book tickets and decrement appropriate references in route-map atomically
   returns map with either :price (for the whole route) and :path (a list of destination names) keys 
          or with :error key that indicates that booking is impossible due to lack of tickets"
  [route-map from to]
  (if (= from to)
    {:path '(), :price 0}
    (dosync
      (swap! transaction-tries inc)
      (let [dijkstra-res (dijkstra route-map from)]
        (if (contains? dijkstra-res to)
          (let [price (get-in dijkstra-res [to :price])
                path (restore-path dijkstra-res to)]
            (doseq [[from to] (partition 2 1 path)]
              (alter (get-in route-map [:forward from to :tickets]) dec))
            {:price price
             :path path})
          {:error true})))))
  
;;;cities
(def spec1 (-> empty-map
             (route "City1" "Capital"    200 5)
             (route "Capital" "City1"    250 5)
             (route "City2" "Capital"    200 5)
             (route "Capital" "City2"    250 5)
             (route "City3" "Capital"    300 3)
             (route "Capital" "City3"    400 3)
             (route "City1" "Town1_X"    50 2)
             (route "Town1_X" "City1"    150 2)
             (route "Town1_X" "TownX_2"  50 2)
             (route "TownX_2" "Town1_X"  150 2)
             (route "Town1_X" "TownX_2"  50 2)
             (route "TownX_2" "City2"    50 3)
             (route "City2" "TownX_2"    150 3)
             (route "City2" "Town2_3"    50 2)
             (route "Town2_3" "City2"    150 2)
             (route "Town2_3" "City3"    50 3)
             (route "City3" "Town2_3"    150 2)))

(defn booking-future [route-map from to init-delay loop-delay]
  (future 
    (Thread/sleep init-delay) 
    (loop [bookings []]
      (Thread/sleep loop-delay)
      (let [booking (book-tickets route-map from to)]
        (if (booking :error)
          bookings
          (recur (conj bookings booking)))))))

(defn print-bookings [name ft]
  (println (str name ":") (count ft) "bookings")
  (doseq [booking ft]
    (println "price:" (booking :price) "path:" (booking :path) )))

(defn run []
  ;;try to tune timeouts in order to all the customers gain at least one booking 
  (let [f1 (booking-future spec1 "City1" "City3" 100 1),
        f2 (booking-future spec1 "City1" "City2" 100 1),
        f3 (booking-future spec1 "City2" "City3" 100 1)]
    (print-bookings "City1->City3:" @f1)
    (print-bookings "City1->City2:" @f2)
    (print-bookings "City2->City3:" @f3)
    ;;replace with you mechanism to monitor a number of transaction restarts
    ;;(println "Total (re-)starts:" @booking.impl/transact-cnt)
    ))
