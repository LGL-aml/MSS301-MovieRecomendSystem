package com.movie.userservice.config;

import com.movie.userservice.entity.Movie;
import com.movie.userservice.entity.MovieCategory;
import com.movie.userservice.entity.MovieCountry;
import com.movie.userservice.repository.MovieCategoryRepository;
import com.movie.userservice.repository.MovieCountryRepository;
import com.movie.userservice.repository.MovieRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
@ConditionalOnProperty(name = "app.catalog.seed-demo", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
public class CatalogDataSeeder implements CommandLineRunner {

    private static final List<ImageAsset> IMAGE_ASSETS = List.of(
            new ImageAsset(
                    "https://phimimg.com/upload/vod/20260603-1/2e03fed51702bd8387cc01b428e2a96b.jpg",
                    "https://phimimg.com/upload/vod/20260603-1/658491161287e882fe760f8e8716d503.jpg"
            ),
            new ImageAsset(
                    "https://phimimg.com/upload/vod/20240822-1/97aa8ce6feea9737ac591a26a289b725.jpg",
                    "https://phimimg.com/upload/vod/docker-compose down\n20240822-1/98b87edeb63d262313f864bc57df93d5.jpg"
            ),
            new ImageAsset(
                    "https://phimimg.com/upload/vod/20260423-1/1f987788a47a6b0e4ade3cff648b996a.jpg",
                    "https://phimimg.com/upload/vod/20260423-1/950380cf1fa0a107247fefbd2b2e2346.jpg"
            ),
            new ImageAsset(
                    "https://phimimg.com/upload/vod/20251002-1/7a26d994bb2583fb46a085d6bcca9292.jpg",
                    "https://phimimg.com/upload/vod/20251118-1/8df208822581a9dae6e43c5aaf7e7042.jpg"
            ),
            new ImageAsset(
                    "https://phimimg.com/upload/vod/20251105-1/342332873a0afc7f75122a213aabbd97.jpg",
                    "https://phimimg.com/upload/vod/20250930-1/b152d95b7f11513dd9194f0da3290cb2.jpg"
            ),
            new ImageAsset(
                    "https://phimimg.com/upload/vod/20251130-1/1d34165f204ccfb7416ef1a4bc710aa9.jpg",
                    "https://phimimg.com/upload/vod/20250929-1/0af12d957d636f3329d5e9b543d1d8c8.jpg"
            )
    );

    private final MovieRepository movieRepository;
    private final MovieCategoryRepository movieCategoryRepository;
    private final MovieCountryRepository movieCountryRepository;

    @Override
    @Transactional
    public void run(String... args) {
        if (movieRepository.count() > 0) {
            return;
        }

        log.info("Seeding movie catalog data...");

        Map<String, MovieCategory> categories = seedCategories();
        Map<String, MovieCountry> countries = seedCountries();

        List<Movie> movies = seedMovies().stream()
                .map(seed -> toMovie(seed, categories, countries))
                .toList();

        movieRepository.saveAll(movies);
        log.info("Movie catalog seeded successfully with {} movies.", movies.size());
    }

    private Map<String, MovieCategory> seedCategories() {
        List<MovieCategory> savedCategories = movieCategoryRepository.saveAll(List.of(
                MovieCategory.builder().slug("hanh-dong").name("Hành động").build(),
                MovieCategory.builder().slug("bi-an").name("Bí ẩn").build(),
                MovieCategory.builder().slug("vien-tuong").name("Viễn tưởng").build(),
                MovieCategory.builder().slug("phieu-luu").name("Phiêu lưu").build(),
                MovieCategory.builder().slug("chinh-kich").name("Chính kịch").build(),
                MovieCategory.builder().slug("co-trang").name("Cổ trang").build(),
                MovieCategory.builder().slug("tinh-cam").name("Tình cảm").build(),
                MovieCategory.builder().slug("anime").name("Anime").build(),
                MovieCategory.builder().slug("giat-gan").name("Giật gân").build(),
                MovieCategory.builder().slug("hai-huoc").name("Hài hước").build()
        ));
        return toCategoryMap(savedCategories);
    }

    private Map<String, MovieCountry> seedCountries() {
        List<MovieCountry> savedCountries = movieCountryRepository.saveAll(List.of(
                MovieCountry.builder().slug("han-quoc").name("Hàn Quốc").build(),
                MovieCountry.builder().slug("trung-quoc").name("Trung Quốc").build(),
                MovieCountry.builder().slug("au-my").name("Âu Mỹ").build(),
                MovieCountry.builder().slug("viet-nam").name("Việt Nam").build(),
                MovieCountry.builder().slug("nhat-ban").name("Nhật Bản").build(),
                MovieCountry.builder().slug("thai-lan").name("Thái Lan").build()
        ));
        return toCountryMap(savedCountries);
    }

    private Map<String, MovieCategory> toCategoryMap(List<MovieCategory> categories) {
        Map<String, MovieCategory> map = new LinkedHashMap<>();
        for (MovieCategory category : categories) {
            map.put(category.getSlug(), category);
        }
        return map;
    }

    private Map<String, MovieCountry> toCountryMap(List<MovieCountry> countries) {
        Map<String, MovieCountry> map = new LinkedHashMap<>();
        for (MovieCountry country : countries) {
            map.put(country.getSlug(), country);
        }
        return map;
    }

    private Movie toMovie(
            SeedMovie seedMovie,
            Map<String, MovieCategory> categories,
            Map<String, MovieCountry> countries
    ) {
        ImageAsset asset = IMAGE_ASSETS.get(seedMovie.assetIndex() % IMAGE_ASSETS.size());
        return Movie.builder()
                .slug(seedMovie.slug())
                .name(seedMovie.name())
                .originName(seedMovie.originName())
                .content(seedMovie.content())
                .posterUrl(asset.posterUrl())
                .thumbUrl(asset.thumbUrl())
                .releaseYear(seedMovie.year())
                .time(seedMovie.time())
                .episodeCurrent(seedMovie.episodeCurrent())
                .episodeTotal(seedMovie.episodeTotal())
                .quality(seedMovie.quality())
                .lang(seedMovie.lang())
                .tmdbType(seedMovie.tmdbType())
                .tmdbVoteAverage(seedMovie.voteAverage())
                .tmdbVoteCount(seedMovie.voteCount())
                .popularityScore(seedMovie.popularityScore())
                .releaseRank(seedMovie.releaseRank())
                .categories(resolveCategories(seedMovie.categorySlugs(), categories))
                .countries(resolveCountries(seedMovie.countrySlugs(), countries))
                .build();
    }

    private Set<MovieCategory> resolveCategories(List<String> slugs, Map<String, MovieCategory> categories) {
        Set<MovieCategory> resolved = new LinkedHashSet<>();
        for (String slug : slugs) {
            MovieCategory category = categories.get(slug);
            if (category != null) {
                resolved.add(category);
            }
        }
        return resolved;
    }

    private Set<MovieCountry> resolveCountries(List<String> slugs, Map<String, MovieCountry> countries) {
        Set<MovieCountry> resolved = new LinkedHashSet<>();
        for (String slug : slugs) {
            MovieCountry country = countries.get(slug);
            if (country != null) {
                resolved.add(country);
            }
        }
        return resolved;
    }

    private List<SeedMovie> seedMovies() {
        return List.of(
                new SeedMovie("bac-si-dao-hoang", "Bác Sĩ Đảo Hoang", "Doctor on the Edge", "Một bác sĩ thiên tài bị đẩy tới hòn đảo biệt lập và buộc phải chữa trị cho những ca bệnh không ai dám nhận.", 0, 2026, "Tập 12", "24 tập", "52 phút/tập", "FHD", "Vietsub", "series", 8.9, 1820, 99, 40, List.of("chinh-kich", "bi-an"), List.of("han-quoc")),
                new SeedMovie("nu-hon-bung-no", "Nụ Hôn Bùng Nổ", "Dynamic Kiss", "Câu chuyện tình yêu vừa hài hước vừa căng thẳng của hai ngôi sao đang bị đẩy vào cùng một chiến dịch truyền thông.", 1, 2026, "Tập 10", "16 tập", "46 phút/tập", "FHD", "Vietsub", "series", 8.3, 1240, 91, 39, List.of("tinh-cam", "hai-huoc"), List.of("han-quoc")),
                new SeedMovie("thoi-vang-son", "Thời Vàng Son", "Our Golden Days", "Một gia đình tài phiệt Hàn Quốc đứng trước nguy cơ tan vỡ khi bí mật đời trước quay trở lại.", 2, 2025, "Tập 37", "50 tập", "60 phút/tập", "FHD", "Vietsub", "series", 8.1, 860, 84, 38, List.of("chinh-kich", "tinh-cam"), List.of("han-quoc")),
                new SeedMovie("mong-ngay-mai-den", "Mong Ngày Mai Đến", "Surely Tomorrow", "Một nữ biên kịch mất trí nhớ phải tự ghép lại những ngày cuối cùng trước vụ tai nạn của mình.", 3, 2026, "Tập 8", "12 tập", "50 phút/tập", "FHD", "Vietsub", "series", 8.0, 640, 82, 37, List.of("bi-an", "tinh-cam"), List.of("han-quoc")),
                new SeedMovie("song-trang-hoan-menh", "Sóng Trăng Hoán Mệnh", "Moon River", "Một công tố viên và một cảnh sát điều tra cùng truy tìm vụ án bắt nguồn từ một nghi lễ cổ xưa.", 4, 2026, "Tập 12", "18 tập", "48 phút/tập", "FHD", "Vietsub", "series", 8.5, 970, 88, 36, List.of("giat-gan", "bi-an"), List.of("han-quoc")),

                new SeedMovie("ngam-bau-ho-diep", "Ngầm Bầu Hồ Điệp", "Sniper Butterfly", "Một nữ sát thủ triều đình trở lại kinh thành để giải mã danh sách phản thần bị che giấu suốt nhiều năm.", 5, 2026, "Tập 23", "24 tập", "45 phút/tập", "FHD", "Vietsub", "series", 8.7, 1500, 96, 35, List.of("co-trang", "hanh-dong"), List.of("trung-quoc")),
                new SeedMovie("truong-an-24-ke", "Trường An 24 Kế", "The Vendetta of An", "Khi cục diện triều đình đảo chiều, một mưu sĩ trẻ phải dùng 24 kế sách để cứu người thân.", 0, 2026, "Tập 8", "28 tập", "42 phút/tập", "FHD", "Vietsub", "series", 8.2, 1110, 89, 34, List.of("co-trang", "bi-an"), List.of("trung-quoc")),
                new SeedMovie("lo-ban-di-van-luc", "Lỗ Ban Dị Vân Lục", "Luban Mysteries", "Những bí khí thất truyền dẫn một nhóm thợ mộc thiên tài tới mạng lưới âm mưu ngầm dưới hoàng thành.", 1, 2025, "Tập 15", "24 tập", "44 phút/tập", "FHD", "Vietsub", "series", 8.0, 720, 80, 33, List.of("co-trang", "phieu-luu"), List.of("trung-quoc")),
                new SeedMovie("chuong-thuong-te-mi", "Chương Thượng Tề Mi", "Aligned Reverence", "Một hôn ước chính trị biến thành cuộc chơi quyền lực giữa hai gia tộc lớn nhất vùng biên.", 2, 2026, "Tập 24", "32 tập", "40 phút/tập", "FHD", "Vietsub", "series", 7.9, 680, 79, 32, List.of("tinh-cam", "co-trang"), List.of("trung-quoc")),
                new SeedMovie("gia-dinh-dac-menh", "Gia Đình Đặc Mệnh", "Sarcastic Family", "Một gia đình hiện đại liên tục bị kéo vào các phi vụ bất thường do bí mật nghề nghiệp của người cha.", 3, 2026, "Tập 6", "18 tập", "38 phút/tập", "FHD", "Vietsub", "series", 7.8, 510, 76, 31, List.of("hai-huoc", "hanh-dong"), List.of("trung-quoc")),

                new SeedMovie("spartacus-gia-toc-ashur", "Spartacus: Gia Tộc Ashur", "Spartacus: House of Ashur", "Sau cái chết của Spartacus, một chiến binh cũ dựng nên đế chế riêng giữa sa mạc đẫm máu.", 4, 2026, "Tập 3", "10 tập", "58 phút/tập", "FHD", "Vietsub", "series", 8.8, 2040, 98, 30, List.of("hanh-dong", "chinh-kich"), List.of("au-my")),
                new SeedMovie("robin-hood-2026", "Robin Hood", "Robin Hood", "Huyền thoại rừng Sherwood trở lại với cuộc chiến quy mô lớn chống lại mạng lưới tham nhũng của hoàng gia.", 5, 2026, "Tập 8", "12 tập", "50 phút/tập", "FHD", "Vietsub", "series", 8.4, 1750, 94, 29, List.of("phieu-luu", "hanh-dong"), List.of("au-my")),
                new SeedMovie("ke-lac-loai", "Kẻ Lạc Loài", "Pluribus", "Một nhóm phi hành gia phát hiện tín hiệu từ nền văn minh đã biến mất, kéo theo chuỗi dị biến sinh học.", 0, 2026, "Tập 7", "8 tập", "55 phút/tập", "4K", "Vietsub", "series", 8.6, 1620, 95, 28, List.of("vien-tuong", "giat-gan"), List.of("au-my")),
                new SeedMovie("dan-dau-mo", "Dẫn Đầu Mỏ", "Landman", "Giữa cuộc chiến dầu khí khốc liệt, một cố vấn chiến lược phải chọn giữa lý tưởng và quyền lực.", 1, 2025, "Tập 5", "10 tập", "54 phút/tập", "FHD", "Vietsub", "series", 8.1, 990, 83, 27, List.of("chinh-kich", "giat-gan"), List.of("au-my")),
                new SeedMovie("georgia-ginny", "Cuộc Hôn Nhân Đầu Của Georgia & Ginny", "George & Mandy's First Marriage", "Một sitcom gia đình xoay quanh cuộc hôn nhân non trẻ và hàng loạt va chạm hài hước.", 2, 2026, "Tập 8", "18 tập", "26 phút/tập", "FHD", "Vietsub", "series", 7.7, 620, 74, 26, List.of("hai-huoc", "tinh-cam"), List.of("au-my")),

                new SeedMovie("mat-troi-phia-ben-kia", "Mặt Trời Phía Bên Kia", "Beyond the Sun", "Một nhóm bạn trẻ tại Sài Gòn mở studio indie và đương đầu áp lực cơm áo lẫn tham vọng nghệ thuật.", 3, 2026, "Tập 16", "20 tập", "42 phút/tập", "FHD", "Vietsub", "series", 8.2, 780, 86, 25, List.of("chinh-kich", "tinh-cam"), List.of("viet-nam")),
                new SeedMovie("vu-dieu-song-dem", "Vũ Điệu Sóng Đêm", "Midnight Tide", "Một DJ underground vô tình trở thành mắt xích quan trọng trong chuyên án truy quét rửa tiền.", 4, 2026, "Tập 10", "12 tập", "44 phút/tập", "FHD", "Vietsub", "series", 8.0, 590, 78, 24, List.of("giat-gan", "hanh-dong"), List.of("viet-nam")),
                new SeedMovie("gio-qua-lang-chai", "Gió Qua Làng Chài", "Sea Breeze Village", "Một thanh niên trở về quê ven biển và đối diện mâu thuẫn giữa gìn giữ làng chài hay phát triển du lịch.", 5, 2025, "Trọn bộ", "1 phim", "112 phút", "FHD", "Vietsub", "movie", 7.9, 430, 72, 23, List.of("chinh-kich"), List.of("viet-nam")),
                new SeedMovie("canh-bac-pho-dem", "Canh Bạc Phố Đêm", "Neon Alley", "Một nữ phóng viên thâm nhập đường dây cá cược xuyên biên giới đang thao túng giải đấu e-sports.", 0, 2026, "Tập 6", "8 tập", "48 phút/tập", "FHD", "Vietsub", "series", 8.4, 910, 90, 22, List.of("giat-gan", "bi-an"), List.of("viet-nam")),

                new SeedMovie("than-kiem-samurai", "Thần Kiếm Samurai", "Blade of Dawn", "Một kiếm sĩ trẻ lên đường bảo vệ thanh kiếm thiêng trước khi nó rơi vào tay thế lực quân phiệt.", 1, 2026, "Tập 11", "24 tập", "24 phút/tập", "FHD", "Vietsub", "series", 8.8, 1880, 97, 21, List.of("anime", "hanh-dong"), List.of("nhat-ban")),
                new SeedMovie("hoa-dang-tan-the", "Hỏa Đăng Tận Thế", "Firelight Protocol", "Một thành phố nổi trên trời sắp sụp đổ và chỉ còn một nhóm kỹ sư trẻ tìm ra lối thoát.", 2, 2026, "Tập 9", "12 tập", "24 phút/tập", "FHD", "Vietsub", "series", 8.5, 1400, 92, 20, List.of("anime", "vien-tuong"), List.of("nhat-ban")),
                new SeedMovie("vu-tru-bong-toi", "Vũ Trụ Bóng Tối", "Dark Orbit", "Hạm đội khảo sát bị mắc kẹt trong vùng không gian nơi ký ức có thể bị đánh cắp.", 3, 2025, "Tập 14", "24 tập", "24 phút/tập", "FHD", "Vietsub", "series", 8.3, 1180, 85, 19, List.of("anime", "vien-tuong"), List.of("nhat-ban")),
                new SeedMovie("du-long-co-gioi", "Dự Long Cơ Giới", "Mechanical Dragon", "Những con rồng máy thức tỉnh sau 500 năm ngủ yên và mở ra cuộc chiến mới giữa các quốc gia.", 4, 2026, "Tập 7", "13 tập", "24 phút/tập", "FHD", "Vietsub", "series", 8.1, 990, 81, 18, List.of("anime", "phieu-luu"), List.of("nhat-ban")),
                new SeedMovie("ky-nguyen-bien-so", "Kỷ Nguyên Biến Số", "Era of Variables", "Một cậu học sinh vô tình mở cổng tới thế giới số nơi mọi lựa chọn đều có thể viết lại lịch sử.", 5, 2026, "Tập 5", "12 tập", "23 phút/tập", "FHD", "Vietsub", "series", 7.9, 700, 77, 17, List.of("anime", "phieu-luu"), List.of("nhat-ban")),

                new SeedMovie("ho-giau-van", "Hổ Giấu Vằn", "Wicked Temptation", "Một điệp vụ ngầm giữa Bangkok bị phá vỡ khi điệp viên và mục tiêu phát sinh tình cảm ngoài dự kiến.", 0, 2026, "Tập 10", "18 tập", "47 phút/tập", "FHD", "Vietsub", "series", 8.2, 870, 87, 16, List.of("giat-gan", "tinh-cam"), List.of("thai-lan")),
                new SeedMovie("yeu-em-bang-ca-the-gioi", "Hình Phạt Vì Yêu Em", "Love's Shattered Reflections", "Một chuyện tình nhiều tổn thương giữa luật sư tài năng và nghệ sĩ thị giác nổi tiếng.", 1, 2026, "Tập 12", "20 tập", "45 phút/tập", "FHD", "Vietsub", "series", 8.0, 650, 75, 15, List.of("tinh-cam", "chinh-kich"), List.of("thai-lan"))
        );
    }

    private record ImageAsset(String posterUrl, String thumbUrl) {
    }

    private record SeedMovie(
            String slug,
            String name,
            String originName,
            String content,
            int assetIndex,
            int year,
            String episodeCurrent,
            String episodeTotal,
            String time,
            String quality,
            String lang,
            String tmdbType,
            double voteAverage,
            int voteCount,
            int popularityScore,
            int releaseRank,
            List<String> categorySlugs,
            List<String> countrySlugs
    ) {
    }
}
