create table restaurant(
 id uuid primary key, owner_id uuid not null references account(id),
 name varchar(100) not null, cuisine varchar(80) not null, city varchar(80) not null,
 street varchar(200) not null, image varchar(500), opens time not null, closes time not null,
 accepting boolean not null, status varchar(24) not null check(status in ('DRAFT','PENDING_APPROVAL','ACTIVE','REJECTED','SUSPENDED','ARCHIVED')),
 rating numeric(2,1) default 0, reviews int default 0, version bigint default 0 not null
);
create index listing on restaurant(status,rating,name);
create index managed on restaurant(owner_id);
create table category(id uuid primary key, restaurant_id uuid not null references restaurant(id), name varchar(60) not null,
 unique(restaurant_id,name),unique(restaurant_id,id));
create table dish(id uuid primary key, restaurant_id uuid not null, category_id uuid not null,
 name varchar(100) not null, description varchar(500), image varchar(500), price numeric(10,2) check(price>0) not null,
 veg boolean not null, available boolean not null, archived boolean default false not null,
 foreign key(restaurant_id,category_id) references category(restaurant_id,id));
create index menu on dish(restaurant_id,archived,available,name);
create table audit(id uuid primary key, actor uuid references account(id), target uuid, action varchar(120), occurred timestamp with time zone default current_timestamp);
