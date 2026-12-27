CREATE TABLE "all_features_json" (
            game_id TEXT PRIMARY KEY,
            data TEXT
        );

CREATE TABLE bets (
	game_id TEXT, 
	bet_datetime DATETIME, 
	bet_status TEXT, 
	bet_amount FLOAT, 
	bet_price BIGINT, 
	bet_location TEXT, 
	bet_profit_loss FLOAT, 
	bet_direction TEXT, 
	bet_line FLOAT
);

CREATE TABLE betting_account (
	datetime DATETIME, 
	balance FLOAT
);

CREATE TABLE "games" (
            game_id TEXT PRIMARY KEY,
            game_datetime TEXT,
            home_team TEXT,
            away_team TEXT,
            open_line FLOAT,
            home_score FLOAT,
            away_score FLOAT,
            game_completed BOOLEAN,
            scores_last_update TEXT,
            odds_last_update TEXT
        );

CREATE TABLE lines (
	game_id VARCHAR NOT NULL, 
	open_line FLOAT, 
	open_line_price FLOAT, 
	current_line FLOAT, 
	current_line_price FLOAT, 
	line_last_update DATETIME, 
	PRIMARY KEY (game_id)
);

CREATE TABLE "predictions" (
            game_id VARCHAR NOT NULL,
            model_variant VARCHAR NOT NULL,
            predicted_at DATETIME,
            open_spread FLOAT,
            prediction_spread FLOAT,
            home_cover_prob FLOAT,
            home_cover_pred BOOLEAN,
            predicted_margin FLOAT,
            pick VARCHAR,
            confidence FLOAT,
            PRIMARY KEY (game_id, model_variant)
        );

CREATE TABLE team_nbastats_general_advanced (
	team_name VARCHAR NOT NULL, 
	to_date DATE NOT NULL, 
	season VARCHAR, 
	season_type VARCHAR, 
	games VARCHAR NOT NULL, 
	gp INTEGER, 
	w INTEGER, 
	l INTEGER, 
	w_pct FLOAT, 
	min FLOAT, 
	e_off_rating FLOAT, 
	off_rating FLOAT, 
	e_def_rating FLOAT, 
	def_rating FLOAT, 
	e_net_rating FLOAT, 
	net_rating FLOAT, 
	ast_pct FLOAT, 
	ast_to FLOAT, 
	ast_ratio FLOAT, 
	oreb_pct FLOAT, 
	dreb_pct FLOAT, 
	reb_pct FLOAT, 
	tm_tov_pct FLOAT, 
	efg_pct FLOAT, 
	ts_pct FLOAT, 
	e_pace FLOAT, 
	pace FLOAT, 
	pace_per40 FLOAT, 
	poss INTEGER, 
	pie FLOAT, 
	PRIMARY KEY (team_name, to_date, games)
);

CREATE TABLE team_nbastats_general_fourfactors (
	team_name VARCHAR NOT NULL, 
	to_date DATE NOT NULL, 
	season VARCHAR, 
	season_type VARCHAR, 
	games VARCHAR NOT NULL, 
	gp INTEGER, 
	w INTEGER, 
	l INTEGER, 
	w_pct FLOAT, 
	min FLOAT, 
	efg_pct FLOAT, 
	fta_rate FLOAT, 
	tm_tov_pct FLOAT, 
	oreb_pct FLOAT, 
	opp_efg_pct FLOAT, 
	opp_fta_rate FLOAT, 
	opp_tov_pct FLOAT, 
	opp_oreb_pct FLOAT, 
	PRIMARY KEY (team_name, to_date, games)
);

CREATE TABLE team_nbastats_general_opponent (
	team_name VARCHAR NOT NULL, 
	to_date DATE NOT NULL, 
	season VARCHAR, 
	season_type VARCHAR, 
	games VARCHAR NOT NULL, 
	gp INTEGER, 
	w INTEGER, 
	l INTEGER, 
	w_pct FLOAT, 
	min FLOAT, 
	opp_fgm FLOAT, 
	opp_fga FLOAT, 
	opp_fg_pct FLOAT, 
	opp_fg3m FLOAT, 
	opp_fg3a FLOAT, 
	opp_fg3_pct FLOAT, 
	opp_ftm FLOAT, 
	opp_fta FLOAT, 
	opp_ft_pct FLOAT, 
	opp_oreb FLOAT, 
	opp_dreb FLOAT, 
	opp_reb FLOAT, 
	opp_ast FLOAT, 
	opp_tov FLOAT, 
	opp_stl FLOAT, 
	opp_blk FLOAT, 
	opp_blka FLOAT, 
	opp_pf FLOAT, 
	opp_pfd FLOAT, 
	opp_pts FLOAT, 
	plus_minus FLOAT, 
	PRIMARY KEY (team_name, to_date, games)
);

CREATE TABLE team_nbastats_general_traditional (
	team_name VARCHAR NOT NULL, 
	to_date DATE NOT NULL, 
	season VARCHAR, 
	season_type VARCHAR, 
	games VARCHAR NOT NULL, 
	gp INTEGER, 
	w INTEGER, 
	l INTEGER, 
	w_pct FLOAT, 
	min FLOAT, 
	fgm FLOAT, 
	fga FLOAT, 
	fg_pct FLOAT, 
	fg3m FLOAT, 
	fg3a FLOAT, 
	fg3_pct FLOAT, 
	ftm FLOAT, 
	fta FLOAT, 
	ft_pct FLOAT, 
	oreb FLOAT, 
	dreb FLOAT, 
	reb FLOAT, 
	ast FLOAT, 
	tov FLOAT, 
	stl FLOAT, 
	blk FLOAT, 
	blka FLOAT, 
	pf FLOAT, 
	pfd FLOAT, 
	pts FLOAT, 
	plus_minus FLOAT, 
	PRIMARY KEY (team_name, to_date, games)
);

