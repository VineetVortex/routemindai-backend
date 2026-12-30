-- Fresh database only. Network structure without operational records.
BEGIN;

CREATE TABLE public.ports (
    port_id bigint NOT NULL,
    port_name character varying(150) NOT NULL,
    port_code character varying(20) NOT NULL,
    port_type character varying(30) NOT NULL,
    city character varying(100) NOT NULL,
    state character varying(100) NOT NULL,
    country character varying(100) DEFAULT 'India'::character varying NOT NULL,
    latitude numeric(9,6),
    longitude numeric(9,6),
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT coordinates_together CHECK (((latitude IS NULL) = (longitude IS NULL))),
    CONSTRAINT valid_latitude CHECK (((latitude >= ('-90'::integer)::numeric) AND (latitude <= (90)::numeric))),
    CONSTRAINT valid_longitude CHECK (((longitude >= ('-180'::integer)::numeric) AND (longitude <= (180)::numeric))),
    CONSTRAINT valid_port_type CHECK (((port_type)::text = ANY ((ARRAY['DRY_PORT'::character varying, 'SEAPORT'::character varying, 'AIR_CARGO'::character varying, 'RIVER_PORT'::character varying])::text[])))
);

ALTER TABLE public.ports ALTER COLUMN port_id ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME public.ports_port_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

CREATE TABLE public.routes (
    route_id bigint NOT NULL,
    source_port_id bigint NOT NULL,
    destination_port_id bigint NOT NULL,
    transport_mode character varying(20) NOT NULL,
    distance_km numeric(10,2),
    estimated_hours numeric(10,2),
    estimated_cost_inr numeric(14,2),
    is_active boolean DEFAULT true NOT NULL,
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT routes_check CHECK ((source_port_id <> destination_port_id)),
    CONSTRAINT routes_distance_km_check CHECK ((distance_km > (0)::numeric)),
    CONSTRAINT routes_estimated_cost_inr_check CHECK ((estimated_cost_inr >= (0)::numeric)),
    CONSTRAINT routes_estimated_hours_check CHECK ((estimated_hours > (0)::numeric)),
    CONSTRAINT routes_transport_mode_check CHECK (((transport_mode)::text = ANY ((ARRAY['ROAD'::character varying, 'RAIL'::character varying, 'SEA'::character varying, 'AIR'::character varying])::text[])))
);

ALTER TABLE public.routes ALTER COLUMN route_id ADD GENERATED ALWAYS AS IDENTITY (
    SEQUENCE NAME public.routes_route_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1
);

ALTER TABLE ONLY public.ports
    ADD CONSTRAINT ports_pkey PRIMARY KEY (port_id);

ALTER TABLE ONLY public.ports
    ADD CONSTRAINT ports_port_code_key UNIQUE (port_code);

ALTER TABLE ONLY public.routes
    ADD CONSTRAINT routes_pkey PRIMARY KEY (route_id);

ALTER TABLE ONLY public.routes
    ADD CONSTRAINT routes_source_port_id_destination_port_id_transport_mode_key UNIQUE (source_port_id, destination_port_id, transport_mode);

ALTER TABLE ONLY public.routes
    ADD CONSTRAINT routes_destination_port_id_fkey FOREIGN KEY (destination_port_id) REFERENCES public.ports(port_id);

ALTER TABLE ONLY public.routes
    ADD CONSTRAINT routes_source_port_id_fkey FOREIGN KEY (source_port_id) REFERENCES public.ports(port_id);
COMMIT;
