package org.ual.algorithm.kmean;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ual.spatialindex.storage.IStore;
import org.ual.spatialindex.storage.Weight;
import org.ual.spatialindex.storage.WeightEntry;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;


public class KMean {
	private static int numOfClusters;	//number of clusters, lable begins with 0
	//public static int numDocs = 162033;		//number of documents
	private static int dimension;	//number of words in all documents
	private static MedoidEntry[] medoids;
	private static int[] assign;	//clustering result: each element in the array represents a document. The value of the element is the cluster label.
	private static ArrayList<DocEntry> docs = new ArrayList<>();
	private static final Logger logger = LogManager.getLogger(KMean.class);
	// Random instance for initialMedoids, if used. KMeansPlusPlus creates its own.
	private static final Random random = new Random(1);


	/**
	 * Calculate Kmeans based on medoids
	 *
	 * @param weights
	 * @param numClusters
	 * @param numMoves
	 * @return
	 */
	public static HashMap<Integer, Integer> calculateKMean(IStore weights, int numClusters, int numMoves) {
		numOfClusters = numClusters;

		int maxid = -1;
		int maxword = -1;

		Iterator<Weight> iter = weights.iterator();
		while (iter.hasNext()){
			Weight we = iter.next();
			int id = we.wordId;
			maxid = Math.max(maxid, id);
			DocEntry de = new DocEntry(id, we.weights.size());

			int j = 0;
			for(WeightEntry entry : we.weights) {
				int word = entry.word;
				double weight = entry.weight;
				de.words[j] = new WordEntry(word, weight);
				maxword = Math.max(maxword, word);
				de.sumOfSquare += Math.pow(weight, 2);
				j++;
			}
			de.sumOfSquare = Math.sqrt(de.sumOfSquare);
			docs.add(de);
		}

		dimension = maxword + 1;
		assign = new int[maxid + 1];
		medoids = new MedoidEntry[numOfClusters];

		int moves = Integer.MAX_VALUE;

		Arrays.fill(assign, -1);

		long start = System.currentTimeMillis();

		//initialMedoids();
		initialMedoidsKMeansPlusPlus();
		initialClustering();
		updateMedoid();
		printResults();

		long end = System.currentTimeMillis();
		logger.info("Medoids and clustering done in: {} ms", (end - start));

		//iteration
		while(moves > numMoves) {
			moves = 0;

			start = System.currentTimeMillis();
			//re-clustering
            for (DocEntry de : docs) {
				int cg = findMedoid(de);
				if (cg != assign[de.id])
                    moves++;

                assign[de.id] = cg;
            }
			updateMedoid();
			printResults();

			end = System.currentTimeMillis();
			logger.debug("Moves: {} Time: {} ms", moves, (end - start));
		}

		logger.info("Final Results:");
		printResults();

		HashMap<Integer, Integer> tree = new HashMap<>();

		for(int c = 0; c < assign.length; c++) {
			logger.debug("assign = {}", assign[c]);
			if(assign[c] == -1)
				continue;
			Integer res = tree.put(c, assign[c]);
			if(res != null) {
				logger.error("Duplicated entry");
				System.exit(-1);
			}
		}
		logger.info("Total time: {} ms", (end - start));

		return tree;
	}



	private static void initialClustering() {
		logger.info("Initial Clustering...");

		for(DocEntry de : docs){
			assign[de.id] = findMedoid(de);
		}
	}



	private static int findMedoid(DocEntry de) {
		double dist = -1;
		int cg = -1;
		for(int i = 0; i < medoids.length; i++){
			double d = cosDist(de, medoids[i]);

			if(dist <= d){
				dist = d;
				cg = i;
			}
		}
		return cg;
	}


	private static void initialMedoidsKMeansPlusPlus() {
		logger.info("Initializing Medoids using K-Means++");
		medoids = new MedoidEntry[numOfClusters];
		Random random = new Random();

		// Step 1: Randomly select the first medoid
		int firstMedoidIndex = random.nextInt(docs.size());
		DocEntry firstMedoid = docs.get(firstMedoidIndex);
		medoids[0] = createMedoidFromDoc(firstMedoid);

		// Step 2: Select the remaining medoids
		for (int i = 1; i < numOfClusters; i++) {
			double[] distances = new double[docs.size()];
			double totalDistance = 0;

			// Calculate the distance of each document to its nearest medoid
			for (int j = 0; j < docs.size(); j++) {
				DocEntry doc = docs.get(j);
				double minDistance = Double.MAX_VALUE;

				for (int k = 0; k < i; k++) {
					double distance = 1 - cosDist(doc, medoids[k]); // Convert similarity to distance
					minDistance = Math.min(minDistance, distance);
				}

				distances[j] = minDistance;
				totalDistance += minDistance;
			}

			// Select the next medoid with probability proportional to the squared distance
			double threshold = random.nextDouble() * totalDistance;
			double cumulativeDistance = 0;

			for (int j = 0; j < docs.size(); j++) {
				cumulativeDistance += distances[j];
				if (cumulativeDistance >= threshold) {
					DocEntry selectedMedoid = docs.get(j);
					medoids[i] = createMedoidFromDoc(selectedMedoid);
					break;
				}
			}
		}
	}

	private static MedoidEntry createMedoidFromDoc(DocEntry doc) {
		MedoidEntry medoid = new MedoidEntry(doc.id, dimension);
		for (WordEntry word : doc.words) {
			medoid.words[word.id] = word.weight;
			medoid.sumOfSquare += Math.pow(word.weight, 2);
		}
		medoid.sumOfSquare = Math.sqrt(medoid.sumOfSquare);
		return medoid;
	}


	public static double cosDist(DocEntry dd, MedoidEntry dm){
		double dist;
		double fz = 0;

		for(WordEntry word : dd.words) {
			fz += word.weight * dm.words[word.id];
		}

		dist = fz / (dd.sumOfSquare * dm.sumOfSquare);
		return dist;
	}

	public static void updateMedoid(){

        for (MedoidEntry medoid : medoids) {
            medoid.cardinality = 0;
            medoid.sumOfSquare = 0;
            Arrays.fill(medoid.words, 0.0);
        }

        for (DocEntry de : docs) {
            int clusterLabel = assign[de.id];
            medoids[clusterLabel].cardinality++;
			for(WordEntry word : de.words) {
				medoids[clusterLabel].words[word.id] += word.weight;
            }
        }

        for (MedoidEntry medoid : medoids) {
            for (int j = 0; j < medoid.words.length; j++) {
                medoid.words[j] /= medoid.cardinality;
                medoid.sumOfSquare += Math.pow(medoid.words[j], 2);
            }
            medoid.sumOfSquare = Math.sqrt(medoid.sumOfSquare);
        }

	}

	public static void printResults() {
		HashMap<Integer, Integer> counter = new HashMap<>();
		for (int docId = 0; docId < assign.length; docId++) {
			int clusterLabel = assign[docId];
			if (clusterLabel != -1) { // Only count assigned documents
				counter.merge(clusterLabel, 1, Integer::sum);
			}
		}

		if (counter.isEmpty() && numOfClusters > 0 && !docs.isEmpty()) {
			logger.info("No documents assigned to any clusters in printResults.");
		} else {
			counter.entrySet().stream()
					.sorted(Map.Entry.comparingByKey()) // Sort by cluster ID for consistent logging
					.forEach(entry -> logger.info("Medoid (Cluster): {} - Members: {}", entry.getKey(), entry.getValue()));
		}
	}

	private KMean() {
		throw new IllegalStateException("Utility class");
	}

}
