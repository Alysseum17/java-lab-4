package ua.kpi.comsys.vthreads;

import java.util.List;

@FunctionalInterface
interface OfferProvider {
    List<TravelOffer> search(String name, SearchQuery query);
}