# FE API Contract

Tai lieu nay tong hop cac API ma frontend dang goi trong `app/service/*`, kem day du field theo `app/types/*`.

## Base URL

### Movie/Genre/Anime

```txt
https://phimapi.com
```

Client: `app/service/api-client.ts`

### Auth

```txt
NEXT_PUBLIC_API_URL
```

Client: `app/service/auth-client.ts`

Luu y: cac auth endpoint trong service dang khai bao khong co dau `/` dau path, vi du `users/login`.

## Danh sach API

| Nhom | Method | Endpoint | Service |
| --- | --- | --- | --- |
| Movie | GET | `/danh-sach/phim-moi-cap-nhat-v2?page={page}` | `getLatestMovies` |
| Movie | GET | `/v1/api/quoc-gia/han-quoc?page=1&sort_field=_id&sort_type=asc&sort_lang=vietsub&category=&year=2026&limit=10` | `getKoreanMovies2026` |
| Movie | GET | `/v1/api/quoc-gia/trung-quoc?page=1&sort_field=_id&sort_type=asc&sort_lang=vietsub&category=&year=2026&limit=10` | `getChineseMovies2026` |
| Movie | GET | `/v1/api/quoc-gia/au-my?page=1&sort_field=_id&sort_type=asc&sort_lang=vietsub&category=&year=2026&limit=10` | `getWesternMovies2026` |
| Movie | GET | `/v1/api/danh-sach/phim-chieu-rap?page=1&sort_field=_id&sort_type=asc&sort_lang=&category=&country=viet-nam&year=2026&limit=10` | `getTrendingSeries2026` |
| Movie | GET | `/phim/{slug}` | `getMovieDetail` |
| Movie | GET | `/v1/api/the-loai/{typeList}?page={page}&sort_field={sort_field}&sort_type={sort_type}&sort_lang={sort_lang}&country={country}&year={year}&limit={limit}` | `getMoviesByGenre` |
| Genre | GET | `/the-loai` | `getGenres` |
| Anime | GET | `/v1/api/danh-sach/hoat-hinh?page={page}&sort_field=_id&sort_type=asc&sort_lang=vietsub&category=hanh-dong&country=nhat-ban&year=&limit=15` | `getAnimeList` |
| Auth | POST | `users/login` | `login` |
| Auth | POST | `users/register` | `register` |

## API chi tiet

### 1. Lay phim moi cap nhat

```http
GET /danh-sach/phim-moi-cap-nhat-v2?page={page}
```

Query params:

| Field | Type | Required | Default FE |
| --- | --- | --- | --- |
| `page` | `number` | Yes | FE truyen vao, thuong la `1` |

Response: `LatestMoviesResponse`

```ts
{
  status: boolean
  msg: string
  items: Movie[]
  pagination: {
    totalItems: number
    totalItemsPerPage: number
    currentPage: number
    totalPages: number
  }
}
```

FE dang dung cho hero va recommendation trong trang chi tiet phim. Cac field movie hay duoc render: `slug`, `name`, `origin_name`, `poster_url`, `thumb_url`, `year`, `episode_current`, `tmdb.type`, `tmdb.voteAverage`, `tmdb.vote_average`.

### 2. Lay phim theo quoc gia nam 2026

```http
GET /v1/api/quoc-gia/han-quoc?page=1&sort_field=_id&sort_type=asc&sort_lang=vietsub&category=&year=2026&limit=10
GET /v1/api/quoc-gia/trung-quoc?page=1&sort_field=_id&sort_type=asc&sort_lang=vietsub&category=&year=2026&limit=10
GET /v1/api/quoc-gia/au-my?page=1&sort_field=_id&sort_type=asc&sort_lang=vietsub&category=&year=2026&limit=10
```

Response: `CountryMoviesResponse`

```ts
{
  status: boolean | string
  msg: string
  data: {
    items: Movie[]
    APP_DOMAIN_CDN_IMAGE: string
  }
}
```

FE dung `APP_DOMAIN_CDN_IMAGE` de ghep voi `poster_url` va `thumb_url` khi path anh khong phai URL day du.

### 3. Lay phim dien anh Viet trending

```http
GET /v1/api/danh-sach/phim-chieu-rap?page=1&sort_field=_id&sort_type=asc&sort_lang=&category=&country=viet-nam&year=2026&limit=10
```

Response: `CountryMoviesResponse`

```ts
{
  status: boolean | string
  msg: string
  data: {
    items: Movie[]
    APP_DOMAIN_CDN_IMAGE: string
  }
}
```

FE render cac field: `slug`, `name`, `origin_name`, `poster_url`, `thumb_url`, `year`, `time`, `category[].name`, `tmdb.vote_average`.

### 4. Lay chi tiet phim

```http
GET /phim/{slug}
```

Path params:

| Field | Type | Required |
| --- | --- | --- |
| `slug` | `string` | Yes |

Response: `MovieDetailResponse`

```ts
{
  status: boolean
  msg: string
  movie: MovieDetail
  episodes: EpisodeServer[]
}
```

`MovieDetail`:

```ts
{
  slug: string
  name: string
  origin_name: string
  content?: string
  poster_url: string
  thumb_url: string
  trailer_url?: string
  year?: number | string
  time?: string
  episode_current?: string
  episode_total?: string
  quality?: string
  lang?: string
  category?: MovieTaxonomy[]
  country?: MovieTaxonomy[]
  actor?: string[]
  director?: string[]
  tmdb?: {
    type?: string
    voteAverage?: number
    voteCount?: number
    vote_average?: number
    vote_count?: number
  }
}
```

`EpisodeServer`:

```ts
{
  server_name: string
  server_data: EpisodeItem[]
}
```

`EpisodeItem`:

```ts
{
  name: string
  slug: string
  filename?: string
  link_embed: string
  link_m3u8?: string
}
```

FE can `episodes[].server_data[].link_embed` de nhung iframe xem phim.

### 5. Lay phim theo the loai

```http
GET /v1/api/the-loai/{typeList}?page={page}&sort_field={sort_field}&sort_type={sort_type}&sort_lang={sort_lang}&country={country}&year={year}&limit={limit}
```

Path params:

| Field | Type | Required |
| --- | --- | --- |
| `typeList` | `string` | Yes |

Query params:

| Field | Type | Required | Default FE | Gia tri FE dang co |
| --- | --- | --- | --- | --- |
| `page` | `number` | No | `1` | So nguyen > 0 |
| `sort_field` | `string` | No | `_id` | `_id`, `modified.time`, `year` |
| `sort_type` | `string` | No | `asc` | `asc`, `desc` |
| `sort_lang` | `string` | No | `""` | `""`, `vietsub`, `thuyet-minh`, `long-tieng` |
| `country` | `string` | No | `""` | `""`, `viet-nam`, `han-quoc`, `trung-quoc`, `hoa-ky`, `nhat-ban`, `thai-lan`, `au-my` |
| `year` | `string` | No | `""` | Nam hien tai ve 12 nam truoc |
| `limit` | `number` | No | `24` | `24`, `36`, `48` |

Response: `GenreMoviesResponse`

```ts
{
  status: boolean
  msg: string
  data: {
    titlePage: string
    type_list: string
    items: Movie[]
    APP_DOMAIN_CDN_IMAGE: string
    params: {
      pagination: {
        totalItems: number
        totalItemsPerPage: number
        currentPage: number
        totalPages: number
      }
    }
  }
}
```

FE render `titlePage`, `items`, `APP_DOMAIN_CDN_IMAGE`, va `params.pagination`.

### 6. Lay danh sach the loai

```http
GET /the-loai
```

Response: `Genre[]`

```ts
[
  {
    _id: string
    name: string
    slug: string
  }
]
```

FE dung trong header dropdown the loai. Link FE tao theo format `/the-loai/{slug}`.

### 7. Lay danh sach anime

```http
GET /v1/api/danh-sach/hoat-hinh?page={page}&sort_field=_id&sort_type=asc&sort_lang=vietsub&category=hanh-dong&country=nhat-ban&year=&limit=15
```

Query params:

| Field | Type | Required | Default FE |
| --- | --- | --- | --- |
| `page` | `number` | No | `1` |
| `sort_field` | `string` | Yes | `_id` |
| `sort_type` | `string` | Yes | `asc` |
| `sort_lang` | `string` | Yes | `vietsub` |
| `category` | `string` | Yes | `hanh-dong` |
| `country` | `string` | Yes | `nhat-ban` |
| `year` | `string` | Yes | `""` |
| `limit` | `number` | Yes | `15` |

Response: `AnimeListResponse`

```ts
{
  status: boolean
  msg: string
  data: {
    titlePage: string
    items: AnimeItem[]
    params: {
      pagination: {
        totalItems: number
        totalItemsPerPage: number
        currentPage: number
        totalPages: number
      }
    }
    APP_DOMAIN_FRONTEND: string
    APP_DOMAIN_CDN_IMAGE: string
  }
}
```

`AnimeItem`:

```ts
{
  _id: string
  name: string
  slug: string
  origin_name: string
  type: string
  poster_url: string
  thumb_url: string
  sub_docquyen: boolean
  chieurap: boolean
  time: string
  episode_current: string
  quality: string
  lang: string
  year: number
  category: AnimeCategory[]
  country: AnimeCountry[]
  tmdb: {
    type: string
    id: string
    season: number | null
    vote_average: number
    vote_count: number
  }
  imdb: {
    id: string | null
  }
  created: {
    time: string
  }
  modified: {
    time: string
  }
}
```

`AnimeCategory` va `AnimeCountry`:

```ts
{
  id: string
  name: string
  slug: string
}
```

### 8. Dang nhap

```http
POST users/login
Content-Type: application/json
```

Request: `LoginRequest`

```ts
{
  username: string
  password: string
}
```

Luu y FE hien tai lay gia tri email tren form va gui vao field `username`.

Response: `LoginResponse`

```ts
{
  status: number
  message?: string
  data: {
    accessToken: string
    user: UserData
  }
}
```

`UserData`:

```ts
{
  userName: string
  email: string
  avatarUrl: string | null
  fullName: string
}
```

FE xu ly thanh cong khi `response.status === 200`, sau do luu:

```txt
localStorage.accessToken = data.accessToken
localStorage.user = JSON.stringify(data.user)
```

Khi loi, FE doc message tai:

```ts
error.response?.data?.message
```

### 9. Dang ky

```http
POST users/register
Content-Type: application/json
```

Request: `RegisterRequest`

```ts
{
  fullName: string
  email: string
  password: string
}
```

Response: `RegisterResponse`

```ts
{
  status: number
  message?: string
  data?: {
    user: UserData
  }
}
```

FE xu ly thanh cong khi `response.status === 200 || response.status === 201`, sau do redirect sang `/auth/signin`.

Khi loi, FE doc message tai:

```ts
error.response?.data?.message
```

## Schema dung chung

### Movie

```ts
{
  slug: string
  name: string
  origin_name: string
  poster_url: string
  thumb_url: string
  year: number | string
  episode_current?: string
  quality?: string
  lang?: string
  time?: string
  category?: Array<{
    id: string
    name: string
    slug: string
  }>
  country?: Array<{
    id: string
    name: string
    slug: string
  }>
  tmdb?: {
    type?: string
    voteAverage?: number
    voteCount?: number
    vote_average?: number
    vote_count?: number
  }
}
```

### MovieTaxonomy

```ts
{
  id: string
  name: string
  slug: string
}
```

## Luu y cho BE

- Cac API movie/genre/anime hien dang map theo response cua `phimapi.com`; neu BE tu phat trien proxy/internal API thi nen giu nguyen shape response tren de FE khong can sua code.
- Field anh `poster_url`, `thumb_url` co the la URL day du hoac path tuong doi. Neu la path tuong doi, FE ghep voi `APP_DOMAIN_CDN_IMAGE`.
- Mot so field rating co ca 2 dang camelCase va snake_case: `voteAverage`/`vote_average`, `voteCount`/`vote_count`. FE dang fallback ca hai, BE nen chon it nhat mot dang nhat quan.
- Auth response `status` la field trong JSON body, FE khong chi dua vao HTTP status.
