-- Review before applying. Only independently reviewed freight alignments belong here.
BEGIN;
CREATE TABLE public.route_geometry (
 route_id bigint PRIMARY KEY REFERENCES public.routes(route_id),
 source_port_id bigint NOT NULL REFERENCES public.ports(port_id),
 destination_port_id bigint NOT NULL REFERENCES public.ports(port_id),
 transport_mode text NOT NULL CHECK (length(trim(transport_mode))>0),
 geometry jsonb NOT NULL CHECK (geometry ? 'type' AND geometry->>'type' IN ('LineString','MultiLineString')
   AND geometry ? 'coordinates' AND jsonb_typeof(geometry->'coordinates')='array'
   AND jsonb_array_length(geometry->'coordinates')>0),
 stops jsonb CHECK (jsonb_typeof(stops)='array'),
 source_url text NOT NULL CHECK (source_url LIKE 'https://%'),
 reviewed_by text NOT NULL CHECK (length(trim(reviewed_by))>0),
 reviewed_at timestamptz NOT NULL,
 CHECK(source_port_id <> destination_port_id)
);
CREATE INDEX route_geometry_endpoints ON public.route_geometry(source_port_id,destination_port_id);
CREATE TABLE public.port_coordinate_sources (
 port_id bigint PRIMARY KEY REFERENCES public.ports(port_id),
 latitude numeric(10,7) NOT NULL CHECK(latitude BETWEEN -90 AND 90),
 longitude numeric(10,7) NOT NULL CHECK(longitude BETWEEN -180 AND 180),
 source_url text NOT NULL CHECK(source_url LIKE 'https://%'),
 reviewed_at timestamptz NOT NULL,
 reviewed_by text NOT NULL CHECK(length(trim(reviewed_by))>0)
);
COMMIT;
