package com.expressivelists

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RatingTest {
    @Test fun allHalfStarsAndUnratedRoundTripWithMetadata() {
        val meta=ItemMetadata("tmdb","438631","Dune","movie",2021,artworkUrl="https://image.tmdb.org/t/p/w342/a.jpg",sourceUrl="https://www.themoviedb.org/movie/438631")
        val entries=(0..10).map { Entry(title="Rating $it",rating=it/2.0,metadata=meta,notes="Private notes") }
        val data=AppData(listOf(Collection(title="Ratings",kind=Kind.FILM,entries=entries)))
        assertEquals(data,Codec.decode(Codec.encode(data)))
        assertEquals("3.5",ratingLabel(3.5));assertEquals("5",ratingLabel(5.0))
    }
    @Test fun oldWholeStarBackupsRemainWholeStars() {
        val data=AppData(listOf(Collection(title="Legacy",kind=Kind.BOOK,entries=listOf(Entry(title="Book",rating=4.0)))))
        for(version in 1..2) {
            val json=JSONObject(Codec.encode(data)).put("version",version)
            json.getJSONArray("lists").getJSONObject(0).getJSONArray("entries").getJSONObject(0).put("rating",4)
            assertEquals(4.0,Codec.decode(json.toString()).lists.single().entries.single().rating,0.0)
        }
    }
    @Test fun invalidFractionsAndNonNumericRatingsAreRejected() {
        val raw=Codec.encode(AppData(listOf(Collection(title="Test",kind=Kind.CUSTOM,entries=listOf(Entry(title="Entry"))))))
        for(value in listOf<Any>(-.5,5.5,3.25,"invalid",JSONObject.NULL)) {
            val json=JSONObject(raw)
            json.getJSONArray("lists").getJSONObject(0).getJSONArray("entries").getJSONObject(0).put("rating",value)
            assertThrows(Exception::class.java) { Codec.decode(json.toString()) }
        }
    }
}
